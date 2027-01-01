package com.fadcam.fadrec.ui;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.FixMethodOrder;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

/** With the old recorder, which everybody has. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
@RunWith(AndroidJUnit4.class)
public class StartWhileClosingOldTest extends StartWhileClosingCase {
    @Override boolean old() { return true; }
}
