package com.vocablearn.core.exception;

import java.time.Instant;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.http.ResponseEntity;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

	@ExceptionHandler(ResourceNotFoundException.class)
	public ResponseEntity<Object> handleNotFound(ResourceNotFoundException ex) {
		return body(HttpStatus.NOT_FOUND, ex.getMessage());
	}

	/** Two submits of the same session raced; the loser is rolled back completely. */
	@ExceptionHandler(ObjectOptimisticLockingFailureException.class)
	public ResponseEntity<Object> handleConflict(ObjectOptimisticLockingFailureException ex) {
		return body(HttpStatus.CONFLICT, "Bu cevap zaten işleniyor, sayfayı yenileyin");
	}

	@ExceptionHandler(BadRequestException.class)
	public ResponseEntity<Object> handleBadRequest(BadRequestException ex) {
		return body(HttpStatus.BAD_REQUEST, ex.getMessage());
	}

	@ExceptionHandler(org.springframework.web.multipart.MaxUploadSizeExceededException.class)
	public ResponseEntity<Object> handleTooLarge(org.springframework.web.multipart.MaxUploadSizeExceededException ex) {
		return body(HttpStatus.PAYLOAD_TOO_LARGE, "Dosya çok büyük (en fazla 25 MB)");
	}

	@ExceptionHandler(BadCredentialsException.class)
	public ResponseEntity<Object> handleBadCredentials(BadCredentialsException ex) {
		return body(HttpStatus.UNAUTHORIZED, "Invalid email or password");
	}

	@ExceptionHandler(MethodArgumentNotValidException.class)
	public ResponseEntity<Object> handleValidation(MethodArgumentNotValidException ex) {
		String message = ex.getBindingResult().getFieldErrors().stream()
				.findFirst()
				.map(e -> e.getField() + ": " + e.getDefaultMessage())
				.orElse("Validation error");
		return body(HttpStatus.BAD_REQUEST, message);
	}

	/** Malformed JSON body. */
	@ExceptionHandler(HttpMessageNotReadableException.class)
	public ResponseEntity<Object> handleUnreadable(HttpMessageNotReadableException ex) {
		return body(HttpStatus.BAD_REQUEST, "Geçersiz istek gövdesi");
	}

	/** Bad path/query value, e.g. an unknown exercise type or a non-numeric id. */
	@ExceptionHandler(MethodArgumentTypeMismatchException.class)
	public ResponseEntity<Object> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
		return body(HttpStatus.BAD_REQUEST, "Geçersiz değer: " + ex.getName());
	}

	@ExceptionHandler(MissingServletRequestParameterException.class)
	public ResponseEntity<Object> handleMissingParam(MissingServletRequestParameterException ex) {
		return body(HttpStatus.BAD_REQUEST, "Eksik parametre: " + ex.getParameterName());
	}

	@ExceptionHandler(HttpRequestMethodNotSupportedException.class)
	public ResponseEntity<Object> handleMethod(HttpRequestMethodNotSupportedException ex) {
		return body(HttpStatus.METHOD_NOT_ALLOWED, "Bu işlem desteklenmiyor");
	}

	@ExceptionHandler(NoResourceFoundException.class)
	public ResponseEntity<Object> handleNoResource(NoResourceFoundException ex) {
		return body(HttpStatus.NOT_FOUND, "Bulunamadı");
	}

	/** {@code ResponseStatusException} and friends keep their own status. */
	@ExceptionHandler(org.springframework.web.ErrorResponseException.class)
	public ResponseEntity<Object> handleErrorResponse(org.springframework.web.ErrorResponseException ex) {
		HttpStatus status = HttpStatus.resolve(ex.getStatusCode().value());
		String detail = ex.getBody().getDetail();
		return body(status == null ? HttpStatus.INTERNAL_SERVER_ERROR : status, detail == null ? "İstek işlenemedi" : detail);
	}

	@ExceptionHandler(org.springframework.security.access.AccessDeniedException.class)
	public ResponseEntity<Object> handleAccessDenied(org.springframework.security.access.AccessDeniedException ex) {
		return body(HttpStatus.FORBIDDEN, "Bu işlem için yetkiniz yok");
	}

	/**
	 * Anything unexpected becomes a JSON 500 here. Without this the error was
	 * forwarded to /error, which the security filter answered with 401, so the
	 * frontend treated a server bug as "not logged in".
	 */
	@ExceptionHandler(Exception.class)
	public ResponseEntity<Object> handleUnexpected(Exception ex) {
		log.error("Unhandled error", ex);
		return body(HttpStatus.INTERNAL_SERVER_ERROR, "Beklenmeyen bir hata oluştu");
	}

	private ResponseEntity<Object> body(HttpStatus status, String message) {
		return ResponseEntity.status(status)
				.body(Map.of("timestamp", Instant.now().toString(), "status", status.value(), "message", message));
	}
}
