package com.qvlx.requirements;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Annotation for framework-configurable requirements traceability.
 * Link code elements to requirement identifiers or Jira issues. The selected project profile
 * defines the meaning and ordering of classification values; this annotation does not certify compliance.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.TYPE, ElementType.METHOD, ElementType.FIELD, ElementType.CONSTRUCTOR})
public @interface Requirements {
    /**
     * Array of requirement IDs (e.g., "REQ-001", "REQ-002")
     * @return requirement IDs or issue keys
     */
    String[] value() default {};
    
    /**
     * Array of Jira URLs linking to requirement tickets
     * @return external requirement URLs
     */
    String[] jiraUrls() default {};
    
    /**
     * Optional description of how this code satisfies the requirements
     * @return implementation rationale
     */
    String description() default "";
    
    /**
     * Framework classification, e.g. DO-178C level A, ISO 26262 ASIL D, or IEC 62304 class C.
     * @return active-profile classification label
     */
    String classification() default "";

    /**
     * Backward-compatible alias for classification; prefer {@link #classification()} in new code.
     * @return legacy classification label
     */
    @Deprecated
    String level() default "";
}
