package com.vocablearn.resources;

import com.vocablearn.core.exception.BadRequestException;
import java.io.IOException;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Component;

/**
 * PDF'in metin katmanını PDFBox ile okur. Görüntüden metin tanıma (OCR)
 * yapılmaz: taranmış PDF'lerde metin katmanı olmadığından boş döner ve
 * çağıran taraf bunu kullanıcıya açıkça bildirir.
 */
@Component
@ResourcesModule
public class PdfTextExtractor {

	static final int MAX_PAGES = 300;

	public record Result(String text, int pages) {

		/** Sayfa başına ortalama harf sayısı çok düşükse metin katmanı yoktur (taranmış PDF). */
		public boolean looksScanned() {
			long letters = text.chars().filter(Character::isLetter).count();
			return pages == 0 || letters < Math.max(40, pages * 30L);
		}
	}

	public Result extract(byte[] bytes) {
		try (PDDocument document = Loader.loadPDF(bytes)) {
			int pages = document.getNumberOfPages();
			PDFTextStripper stripper = new PDFTextStripper();
			stripper.setLineSeparator("\n");
			stripper.setParagraphEnd("\n");
			stripper.setPageEnd("\n\n");
			stripper.setStartPage(1);
			stripper.setEndPage(Math.min(pages, MAX_PAGES));
			return new Result(stripper.getText(document), pages);
		} catch (InvalidPasswordException e) {
			throw new BadRequestException("Bu PDF şifreli; şifresiz bir kopyasını yükleyin.");
		} catch (IOException e) {
			throw new BadRequestException("Dosya okunamadı; geçerli bir PDF olduğundan emin olun.");
		}
	}
}
