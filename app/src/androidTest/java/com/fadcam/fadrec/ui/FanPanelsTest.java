package com.fadcam.fadrec.ui;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.FixMethodOrder;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

/** Layers, pages and projects, from the fan. */
@RunWith(AndroidJUnit4.class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class FanPanelsTest extends HoverPanelsTest {
    @Override boolean fan() { return true; }
}
