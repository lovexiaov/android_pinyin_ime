/*
 * Copyright (C) 2026 The Android Pinyin IME contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.inputmethod.pinyin;

import android.app.Activity;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.TextView;

/** Small dark editor used to add or edit a common phrase. */
public class PhraseEditActivity extends Activity {
  public static final String EXTRA_INDEX = "phrase_index";

  private EditText mEditText;
  private PhraseStore mStore;
  private int mIndex = -1;

  @Override protected void onCreate(Bundle savedInstanceState) {
    setTheme(R.style.EditorTheme);
    super.onCreate(savedInstanceState);
    setContentView(R.layout.activity_phrase_edit);

    mStore = PhraseStore.getInstance(this);
    mIndex = getIntent().getIntExtra(EXTRA_INDEX, -1);
    String existing = mStore.getPhrase(mIndex);

    TextView title = (TextView) findViewById(R.id.phrase_edit_title);
    mEditText = (EditText) findViewById(R.id.phrase_edit_text);
    View cancel = findViewById(R.id.phrase_edit_cancel);
    View save = findViewById(R.id.phrase_edit_save);

    title.setText(mIndex >= 0 && null != existing
        ? R.string.phrase_editor_title_edit : R.string.phrase_editor_title_new);
    if (null != existing) {
      mEditText.setText(existing);
      mEditText.setSelection(existing.length());
    }
    mEditText.requestFocus();

    cancel.setOnClickListener(new View.OnClickListener() {
      @Override public void onClick(View v) {
        finish();
      }
    });
    save.setOnClickListener(new View.OnClickListener() {
      @Override public void onClick(View v) {
        savePhrase();
      }
    });

    getWindow().setSoftInputMode(
        WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
            | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    applyInsets(findViewById(R.id.phrase_edit_root));
  }

  private void savePhrase() {
    String text = mEditText.getText() == null ? "" : mEditText.getText().toString();
    if (text.trim().length() == 0) {
      mEditText.setError(getString(R.string.phrase_editor_empty_error));
      return;
    }
    if (mIndex >= 0) {
      if (!mStore.updatePhrase(mIndex, text)) {
        mStore.addPhrase(text);
      }
    } else {
      mStore.addPhrase(text);
    }
    finish();
  }

  private void applyInsets(final View root) {
    if (null == root || Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) return;
    root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
      @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
        int top;
        int bottom;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
          android.graphics.Insets bars =
              insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.ime());
          top = bars.top;
          bottom = bars.bottom;
        } else {
          top = insets.getSystemWindowInsetTop();
          bottom = insets.getSystemWindowInsetBottom();
        }
        if (v.getPaddingTop() != top || v.getPaddingBottom() != bottom) {
          v.setPadding(v.getPaddingLeft(), top, v.getPaddingRight(), bottom);
        }
        return insets;
      }
    });
    root.requestApplyInsets();
  }
}
