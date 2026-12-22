package com.nhaceq.app;

import static org.junit.Assert.assertEquals;

import android.view.View;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public class Android15Test {
    @Test
    public void contentStaysClearOfSystemBars() {
        View content = Robolectric.buildActivity(EqActivity.class).setup().get()
                .findViewById(android.R.id.content);
        ViewCompat.dispatchApplyWindowInsets(content, new WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, 48, 0, 0))
                .setInsets(WindowInsetsCompat.Type.navigationBars(), Insets.of(0, 0, 0, 96)).build());
        assertEquals(48, content.getPaddingTop());
        assertEquals(96, content.getPaddingBottom());
    }
}