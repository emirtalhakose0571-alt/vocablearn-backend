package com.vocablearn.adaptive;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

/**
 * Bu modülün bean'leri yalnızca {@code app.modules.adaptive.enabled} ve
 * {@code app.modules.analysis.enabled} ikisi de açıkken oluşur (kişisel
 * çalışma, analiz modülünün zayıflık verisine dayanır).
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@ConditionalOnProperty(prefix = "app.modules", name = {"adaptive.enabled", "analysis.enabled"}, havingValue = "true",
		matchIfMissing = true)
public @interface AdaptiveModule {
}
