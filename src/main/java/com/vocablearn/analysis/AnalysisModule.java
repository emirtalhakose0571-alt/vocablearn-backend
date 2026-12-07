package com.vocablearn.analysis;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

/**
 * Bu modüle ait bean'ler yalnızca {@code app.modules.analysis.enabled=true}
 * iken (varsayılan) oluşturulur. {@code false} yapılırsa egzersizler aynen
 * çalışmaya devam eder, sadece cevaplar analiz edilmez ve /api/progress kapanır.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@ConditionalOnProperty(prefix = "app.modules.analysis", name = "enabled", havingValue = "true", matchIfMissing = true)
public @interface AnalysisModule {
}
