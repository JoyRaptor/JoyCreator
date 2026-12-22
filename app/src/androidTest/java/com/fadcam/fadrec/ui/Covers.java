package com.fadcam.fadrec.ui;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** The lines of tasks/HOVER_WIDGET_CONTRACT.md a test proves (tools/check_hover_contract.py reads this). */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
@interface Covers {
    String[] value();
}
