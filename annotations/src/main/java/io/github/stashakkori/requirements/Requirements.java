package io.github.stashakkori.requirements;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * @deprecated Migrate imports to {@code com.qvlx.requirements.Requirements}.
 * This compatibility annotation is retained so pre-release projects continue to be scanned.
 */
@Deprecated
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.TYPE, ElementType.METHOD, ElementType.FIELD, ElementType.CONSTRUCTOR})
public @interface Requirements {
    /** @return requirement IDs or issue keys */
    String[] value() default {};
    /** @return external requirement URLs */
    String[] jiraUrls() default {};
    /** @return implementation rationale */
    String description() default "";
    /** @return framework classification */
    String classification() default "";
    /** @return legacy classification */
    @Deprecated
    String level() default "";
}
