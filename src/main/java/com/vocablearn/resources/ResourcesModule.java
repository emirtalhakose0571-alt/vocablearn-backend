package com.vocablearn.resources;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

/** Bean'ler yalnızca {@code app.modules.resources.enabled=true} iken (varsayılan) oluşur. */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@ConditionalOnProperty(prefix = "app.modules.resources", name = "enabled", havingValue = "true", matchIfMissing = true)
public @interface ResourcesModule {
}
