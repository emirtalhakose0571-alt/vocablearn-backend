package com.vocablearn.resources;

import com.vocablearn.core.exception.BadRequestException;
import com.vocablearn.core.security.AppUserPrincipal;
import java.io.IOException;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@ResourcesModule
@RequestMapping("/api/resources")
@RequiredArgsConstructor
public class ResourceController {

	private final ResourceService resourceService;

	@GetMapping
	public List<ResourceDto> list(@AuthenticationPrincipal AppUserPrincipal principal) {
		return resourceService.list(principal.getId(), isAdmin(principal));
	}

	@PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	@ResponseStatus(HttpStatus.CREATED)
	public ResourceDto upload(@AuthenticationPrincipal AppUserPrincipal principal,
			@RequestParam("file") MultipartFile file,
			@RequestParam(value = "exam", required = false) String exam,
			@RequestParam(value = "title", required = false) String title) {
		if (file == null || file.isEmpty()) {
			throw new BadRequestException("Bir PDF dosyası seçin.");
		}
		try {
			return resourceService.upload(principal.getId(), file.getOriginalFilename(), file.getBytes(), exam, title);
		} catch (IOException e) {
			throw new BadRequestException("Dosya okunamadı.");
		}
	}

	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@AuthenticationPrincipal AppUserPrincipal principal, @PathVariable long id) {
		resourceService.delete(principal.getId(), isAdmin(principal), id);
	}

	private static boolean isAdmin(AppUserPrincipal principal) {
		return principal.getAuthorities().stream().anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
	}
}
