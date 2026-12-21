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

package cn.lovexiaov.lite.ime.ui;

import android.app.AlertDialog;
import android.app.Dialog;
import android.content.DialogInterface;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import cn.lovexiaov.lite.ime.ClipboardHistoryManager;
import cn.lovexiaov.lite.ime.EmojiHistory;
import cn.lovexiaov.lite.ime.PhraseStore;
import cn.lovexiaov.lite.ime.PinyinIME;
import cn.lovexiaov.lite.ime.R;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Unified tool panel shown above the keyboard. It hosts clipboard history,
 * user phrases and emoji/kaomoji in three tabs. All data stays on device.
 */
public class ToolPanel {
  public static final int TAB_CLIPBOARD = 0;
  public static final int TAB_PHRASES = 1;
  public static final int TAB_EMOJI = 2;

  private final PinyinIME mIme;
  private final Dialog mDialog;
  private final ScrollView mScroll;
  private final LinearLayout mContent;
  private final TextView[] mTabs = new TextView[3];

  private final int mLabelColor;
  private final int mFootnoteColor;
  private final int mAccentColor;
  private final int mDestructiveColor;

  private int mTab = TAB_CLIPBOARD;

  public ToolPanel(PinyinIME ime) {
    mIme = ime;
    mLabelColor = ime.getResources().getColor(R.color.label_color);
    mFootnoteColor = ime.getResources().getColor(R.color.footnote_color);
    mAccentColor = ime.getResources().getColor(R.color.accent);
    mDestructiveColor = ime.getResources().getColor(R.color.destructive);

    mDialog = new Dialog(ime, android.R.style.Theme_DeviceDefault_Light_Dialog);
    mDialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

    LayoutInflater inflater = LayoutInflater.from(ime);
    View root = inflater.inflate(R.layout.tool_panel, null);
    FrameLayout wrapper = new FrameLayout(ime);
    int margin = dp(12);
    wrapper.setPadding(margin, margin, margin, margin);
    wrapper.addView(root, new FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    mDialog.setContentView(wrapper);
    mDialog.setCanceledOnTouchOutside(true);

    Window window = mDialog.getWindow();
    if (null != window) {
      window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
      ime.attachImeDialog(window);
      WindowManager.LayoutParams lp = window.getAttributes();
      lp.width = WindowManager.LayoutParams.MATCH_PARENT;
      lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
      lp.gravity = Gravity.CENTER;
      window.setAttributes(lp);
    }

    mTabs[0] = (TextView) root.findViewById(R.id.tool_tab_clipboard);
    mTabs[1] = (TextView) root.findViewById(R.id.tool_tab_phrases);
    mTabs[2] = (TextView) root.findViewById(R.id.tool_tab_emoji);
    mScroll = (ScrollView) root.findViewById(R.id.tool_scroll);
    mContent = (LinearLayout) root.findViewById(R.id.tool_content);

    for (int i = 0; i < mTabs.length; i++) {
      final int tab = i;
      mTabs[i].setOnClickListener(new View.OnClickListener() {
        @Override public void onClick(View v) {
          selectTab(tab);
        }
      });
    }

    DisplayMetrics dm = ime.getResources().getDisplayMetrics();
    int scrollHeight = Math.max(dp(200), (int) (dm.heightPixels * 0.40f));
    scrollHeight = Math.min(scrollHeight, Math.max(dp(160), dm.heightPixels - dp(180)));
    ViewGroup.LayoutParams slp = mScroll.getLayoutParams();
    slp.height = scrollHeight;
    mScroll.setLayoutParams(slp);
  }

  public void show() {
    if (mDialog.isShowing()) return;
    updateTabs();
    render();
    mScroll.scrollTo(0, 0);
    mDialog.show();
  }

  /** Opens the panel directly on the requested tab. */
  public void show(int tab) {
    if (tab >= TAB_CLIPBOARD && tab <= TAB_EMOJI) {
      mTab = tab;
    }
    show();
  }

  public void dismiss() {
    if (mDialog.isShowing()) mDialog.dismiss();
  }

  public boolean isShowing() {
    return mDialog.isShowing();
  }

  private void selectTab(int tab) {
    if (mTab == tab) return;
    mTab = tab;
    updateTabs();
    render();
    mScroll.scrollTo(0, 0);
  }

  private void updateTabs() {
    for (int i = 0; i < mTabs.length; i++) {
      boolean selected = i == mTab;
      mTabs[i].setSelected(selected);
      mTabs[i].setTextColor(selected ? mAccentColor : mFootnoteColor);
      mTabs[i].setTypeface(selected ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
    }
  }

  private void render() {
    mContent.removeAllViews();
    if (TAB_CLIPBOARD == mTab) {
      buildClipboardTab();
    } else if (TAB_PHRASES == mTab) {
      buildPhrasesTab();
    } else {
      buildEmojiTab();
    }
  }

  private void refreshKeepingScroll() {
    final int scrollY = mScroll.getScrollY();
    render();
    mScroll.post(new Runnable() {
      @Override public void run() {
        mScroll.scrollTo(0, scrollY);
      }
    });
  }

  // ---------------------------------------------------------------- clipboard

  private void buildClipboardTab() {
    final ClipboardHistoryManager clipboard = ClipboardHistoryManager.getInstance(mIme);
    final List<ClipboardHistoryManager.Entry> entries = clipboard.getEntries();

    addHeader(mIme.getString(R.string.tool_count, entries.size()),
        entries.isEmpty() ? null : mIme.getString(R.string.tool_clear),
        new View.OnClickListener() {
          @Override public void onClick(View v) {
            showConfirm(mIme.getString(R.string.tool_clipboard_clear_title),
                mIme.getString(R.string.tool_clipboard_clear_message),
                mIme.getString(R.string.tool_clear_confirm),
                new Runnable() {
                  @Override public void run() {
                    clipboard.clear();
                    refreshKeepingScroll();
                  }
                });
          }
        });

    if (entries.isEmpty()) {
      addEmptyState(mIme.getString(R.string.tool_clipboard_empty));
      return;
    }

    for (final ClipboardHistoryManager.Entry entry : entries) {
      LinearLayout row = createRow();
      row.setOnClickListener(new View.OnClickListener() {
        @Override public void onClick(View v) {
          commitAndDismiss(entry.text);
        }
      });

      TextView preview = createPreview(entry.text);
      row.addView(preview, new LinearLayout.LayoutParams(
          0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

      final String pinLabel = mIme.getString(
          entry.pinned ? R.string.tool_pin_on : R.string.tool_pin_off);
      TextView pinButton = createActionButton(pinLabel,
          entry.pinned ? mAccentColor : mFootnoteColor, 19);
      pinButton.setContentDescription(mIme.getString(
          entry.pinned ? R.string.tool_pin_on_desc : R.string.tool_pin_off_desc));
      pinButton.setOnClickListener(new View.OnClickListener() {
        @Override public void onClick(View v) {
          clipboard.setPinned(entry.text, !entry.pinned);
          refreshKeepingScroll();
        }
      });
      row.addView(pinButton, wrapWithLeftMargin(6));

      TextView deleteButton = createActionButton(
          mIme.getString(R.string.tool_delete_symbol), mFootnoteColor, 20);
      deleteButton.setContentDescription(mIme.getString(R.string.tool_delete));
      deleteButton.setOnClickListener(new View.OnClickListener() {
        @Override public void onClick(View v) {
          clipboard.removeEntry(entry.text);
          refreshKeepingScroll();
        }
      });
      row.addView(deleteButton, wrapWithLeftMargin(6));
      mContent.addView(row, new LinearLayout.LayoutParams(
          ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }
  }

  // ------------------------------------------------------------------ phrases

  private void buildPhrasesTab() {
    final PhraseStore store = PhraseStore.getInstance(mIme);
    final List<String> phrases = store.getPhrases();

    addHeader(mIme.getString(R.string.tool_count, phrases.size()),
        mIme.getString(R.string.tool_add),
        new View.OnClickListener() {
          @Override public void onClick(View v) {
            dismiss();
            mIme.launchPhraseEditor(-1);
          }
        });

    if (phrases.isEmpty()) {
      addEmptyState(mIme.getString(R.string.tool_phrases_empty));
      return;
    }

    for (int i = 0; i < phrases.size(); i++) {
      final int index = i;
      final String phrase = phrases.get(i);
      LinearLayout row = createRow();
      row.setOnClickListener(new View.OnClickListener() {
        @Override public void onClick(View v) {
          commitAndDismiss(phrase);
        }
      });

      TextView preview = createPreview(phrase);
      row.addView(preview, new LinearLayout.LayoutParams(
          0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

      TextView editButton = createActionButton(
          mIme.getString(R.string.tool_edit), mAccentColor, 13);
      editButton.setOnClickListener(new View.OnClickListener() {
        @Override public void onClick(View v) {
          dismiss();
          mIme.launchPhraseEditor(index);
        }
      });
      row.addView(editButton, wrapWithLeftMargin(6));

      TextView deleteButton = createActionButton(
          mIme.getString(R.string.tool_delete), mDestructiveColor, 13);
      deleteButton.setOnClickListener(new View.OnClickListener() {
        @Override public void onClick(View v) {
          showConfirm(mIme.getString(R.string.tool_phrase_delete_title),
              mIme.getString(R.string.tool_phrase_delete_message),
              mIme.getString(R.string.tool_delete),
              new Runnable() {
                @Override public void run() {
                  store.removePhrase(index);
                  refreshKeepingScroll();
                }
              });
        }
      });
      row.addView(deleteButton, wrapWithLeftMargin(6));
      mContent.addView(row, new LinearLayout.LayoutParams(
          ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }
  }

  // -------------------------------------------------------------------- emoji

  private void buildEmojiTab() {
    EmojiHistory history = EmojiHistory.getInstance(mIme);
    List<String> recent = history.getRecent();
    if (!recent.isEmpty()) {
      addSectionLabel(mIme.getString(R.string.tool_emoji_recent));
      addGrid(recent, 7, 24f, true);
    }

    addSectionLabel(mIme.getString(R.string.tool_emoji_emoji));
    String[] emojiArray = mIme.getResources().getStringArray(R.array.emoji_list);
    addGrid(new ArrayList<String>(Arrays.asList(emojiArray)), 7, 24f, true);

    addSectionLabel(mIme.getString(R.string.tool_emoji_kaomoji));
    String[] kaomojiArray = mIme.getResources().getStringArray(R.array.kaomoji_list);
    addGrid(new ArrayList<String>(Arrays.asList(kaomojiArray)), 4, 15f, false);
  }

  private void addGrid(List<String> items, int columns, float textSizeSp,
      final boolean rememberRecent) {
    int index = 0;
    while (index < items.size()) {
      LinearLayout row = new LinearLayout(mIme);
      row.setOrientation(LinearLayout.HORIZONTAL);
      row.setLayoutParams(new LinearLayout.LayoutParams(
          ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
      for (int col = 0; col < columns; col++) {
        if (index < items.size()) {
          final String item = items.get(index);
          index++;
          TextView cell = new TextView(mIme);
          cell.setText(item);
          cell.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSizeSp);
          cell.setTextColor(mLabelColor);
          cell.setGravity(Gravity.CENTER);
          cell.setMinHeight(dp(44));
          cell.setPadding(dp(4), dp(4), dp(4), dp(4));
          cell.setBackgroundResource(R.drawable.tool_cell_bg);
          cell.setClickable(true);
          cell.setFocusable(true);
          cell.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
              if (rememberRecent) {
                EmojiHistory.getInstance(mIme).record(item);
              }
              mIme.commitToolText(item);
              refreshKeepingScroll();
            }
          });
          row.addView(cell, new LinearLayout.LayoutParams(
              0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        } else {
          View spacer = new View(mIme);
          row.addView(spacer, new LinearLayout.LayoutParams(
              0, 1, 1f));
        }
      }
      mContent.addView(row);
    }
  }

  private void commitAndDismiss(String text) {
    mIme.commitToolText(text);
    dismiss();
  }

  private void showConfirm(String title, String message, String positiveText,
      final Runnable onConfirm) {
    AlertDialog.Builder builder = new AlertDialog.Builder(mIme,
        android.R.style.Theme_DeviceDefault_Light_Dialog_Alert);
    builder.setTitle(title);
    builder.setMessage(message);
    builder.setPositiveButton(positiveText, new DialogInterface.OnClickListener() {
      @Override public void onClick(DialogInterface dialog, int which) {
        onConfirm.run();
      }
    });
    builder.setNegativeButton(R.string.tool_cancel, null);
    AlertDialog dialog = builder.create();
    mIme.attachImeDialog(dialog.getWindow());
    dialog.show();
  }

  private void addHeader(String title, String actionText, View.OnClickListener action) {
    LinearLayout header = new LinearLayout(mIme);
    header.setOrientation(LinearLayout.HORIZONTAL);
    header.setGravity(Gravity.CENTER_VERTICAL);
    header.setPadding(dp(4), dp(2), dp(2), dp(4));

    TextView titleView = new TextView(mIme);
    titleView.setText(title);
    titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
    titleView.setTextColor(mFootnoteColor);
    header.addView(titleView, new LinearLayout.LayoutParams(
        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

    if (null != actionText) {
      TextView actionView = new TextView(mIme);
      actionView.setText(actionText);
      actionView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
      actionView.setTextColor(mAccentColor);
      actionView.setGravity(Gravity.CENTER);
      actionView.setMinHeight(dp(36));
      actionView.setPadding(dp(14), 0, dp(14), 0);
      actionView.setBackgroundResource(R.drawable.tool_button_bg);
      actionView.setClickable(true);
      actionView.setFocusable(true);
      actionView.setOnClickListener(action);
      header.addView(actionView, new LinearLayout.LayoutParams(
          ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)));
    }

    mContent.addView(header, new LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
  }

  private void addSectionLabel(String text) {
    TextView label = new TextView(mIme);
    label.setText(text);
    label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
    label.setTextColor(mFootnoteColor);
    label.setPadding(dp(4), dp(10), dp(4), dp(4));
    mContent.addView(label, new LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
  }

  private void addEmptyState(String text) {
    TextView empty = new TextView(mIme);
    empty.setText(text);
    empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
    empty.setTextColor(mFootnoteColor);
    empty.setGravity(Gravity.CENTER);
    empty.setLineSpacing(0, 1.25f);
    empty.setPadding(dp(16), dp(36), dp(16), dp(36));
    mContent.addView(empty, new LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
  }

  private LinearLayout createRow() {
    LinearLayout row = new LinearLayout(mIme);
    row.setOrientation(LinearLayout.HORIZONTAL);
    row.setGravity(Gravity.CENTER_VERTICAL);
    row.setBackgroundResource(R.drawable.tool_row_bg);
    row.setClickable(true);
    row.setFocusable(true);
    row.setPadding(dp(8), dp(3), dp(4), dp(3));
    row.setMinimumHeight(dp(48));
    return row;
  }

  private TextView createPreview(String text) {
    TextView preview = new TextView(mIme);
    preview.setText(text);
    preview.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
    preview.setTextColor(mLabelColor);
    preview.setMaxLines(2);
    preview.setEllipsize(TextUtils.TruncateAt.END);
    preview.setGravity(Gravity.CENTER_VERTICAL);
    preview.setPadding(dp(2), dp(8), dp(6), dp(8));
    return preview;
  }

  private TextView createActionButton(String label, int color, float textSizeSp) {
    TextView button = new TextView(mIme);
    button.setText(label);
    button.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSizeSp);
    button.setTextColor(color);
    button.setGravity(Gravity.CENTER);
    button.setMinWidth(dp(40));
    button.setMinHeight(dp(40));
    button.setPadding(dp(8), 0, dp(8), 0);
    button.setBackgroundResource(R.drawable.tool_button_bg);
    button.setClickable(true);
    button.setFocusable(true);
    return button;
  }

  private LinearLayout.LayoutParams wrapWithLeftMargin(int leftDp) {
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.WRAP_CONTENT, dp(40));
    lp.leftMargin = dp(leftDp);
    return lp;
  }

  private int dp(int value) {
    return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
        mIme.getResources().getDisplayMetrics());
  }
}
