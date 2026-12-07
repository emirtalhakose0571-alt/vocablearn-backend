package com.vocablearn.adaptive;

import static org.assertj.core.api.Assertions.assertThat;

import com.vocablearn.adaptive.ContentIndex.ConceptItem;
import com.vocablearn.adaptive.ContentIndex.Snapshot;
import com.vocablearn.exercise.session.IssuedItem;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/** Runs every template over the real seed content: catches bad content and weak rules early. */
@SpringBootTest
@ActiveProfiles("test")
class TemplateCoverageTest {

	@Autowired
	private ContentIndex contentIndex;

	@Test
	void realContentIsRenderableAndValid() {
		Snapshot index = contentIndex.get();
		assertThat(index.ofKind("vocab")).hasSizeGreaterThan(900);
		assertThat(index.examById()).hasSizeGreaterThan(1000);
		assertThat(index.corpus()).isNotEmpty();

		int[] renderable = new int[3];
		int[] cloze = new int[3];
		List<String> kinds = List.of("vocab", "conj", "modal");
		for (int k = 0; k < kinds.size(); k++) {
			for (ConceptItem c : index.ofKind(kinds.get(k))) {
				if (TemplateEngine.renderable(c, index)) {
					renderable[k]++;
				}
				Template clozeTemplate = switch (kinds.get(k)) {
					case "vocab" -> Template.VOCAB_CLOZE;
					case "conj" -> Template.CONJ_CLOZE;
					default -> Template.MODAL_CLOZE;
				};
				PlannedUnit unit = PlannedUnit.concept(PlannedUnit.Reason.NEW, c.conceptKey(), c.skillKey(), 2, 0);
				for (long seed = 1; seed <= 3; seed++) {
					Optional<IssuedItem> item = TemplateEngine.render(clozeTemplate, c, unit, index, UserContext.empty(),
							"i1", new Random(seed));
					if (item.isPresent()) {
						assertThat(TemplateValidator.validate(item.get(), null)).as(c.conceptKey()).isEmpty();
						if (seed == 1) {
							cloze[k]++;
						}
					}
				}
			}
		}
		System.out.printf("renderable vocab=%d/%d conj=%d/%d modal=%d/%d; cloze vocab=%d conj=%d modal=%d%n",
				renderable[0], index.ofKind("vocab").size(), renderable[1], index.ofKind("conj").size(), renderable[2],
				index.ofKind("modal").size(), cloze[0], cloze[1], cloze[2]);
		assertThat(renderable[0]).isGreaterThanOrEqualTo((int) (0.99 * index.ofKind("vocab").size()));
		assertThat(renderable[1]).isEqualTo(index.ofKind("conj").size());
		assertThat(renderable[2]).isEqualTo(index.ofKind("modal").size());
		assertThat(cloze[0]).isGreaterThanOrEqualTo(700);
		assertThat(cloze[1]).isGreaterThanOrEqualTo(80);
		assertThat(cloze[2]).isGreaterThanOrEqualTo(55);
	}
}
