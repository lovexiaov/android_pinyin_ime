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
import android.content.DialogInterface;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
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
 * Unified tool page that takes over the keyboard area (instead of a modal
 * popup). It hosts clipboard history, user phrases and emoji/kaomoji in three
 * tabs. All data stays on device.
 */
public class ToolPanel {
  public static final int TAB_CLIPBOARD = 0;
  public static final int TAB_PHRASES = 1;
  public static final int TAB_EMOJI = 2;
  public static final int TAB_EDIT = 3;

  private static final int EMOJI_CAT_RECENT = 0;
  private static final int EMOJI_CAT_KAOMOJI = 10;
  private static final int[] EMOJI_CATEGORY_ARRAYS = {
      R.array.emoji_list,
      R.array.emoji_people,
      R.array.emoji_animals,
      R.array.emoji_food,
      R.array.emoji_activity,
      R.array.emoji_travel,
      R.array.emoji_objects,
      R.array.emoji_symbols,
      R.array.emoji_flags,
  };
  private static final int[] EMOJI_CATEGORY_LABELS = {
      R.string.tool_emoji_recent,
      R.string.tool_emoji_emoji,
      R.string.tool_emoji_cat_people,
      R.string.tool_emoji_cat_animals,
      R.string.tool_emoji_cat_food,
      R.string.tool_emoji_cat_activity,
      R.string.tool_emoji_cat_travel,
      R.string.tool_emoji_cat_objects,
      R.string.tool_emoji_cat_symbols,
      R.string.tool_emoji_cat_flags,
      R.string.tool_emoji_kaomoji,
  };

  private final PinyinIME mIme;
  private final View mRoot;
  private final ScrollView mScroll;
  private final LinearLayout mContent;
  private final TextView[] mTabs = new TextView[4];
  private final HorizontalScrollView mEmojiCategoryScroll;
  private final LinearLayout mEmojiCategoryBar;
  private final List<TextView> mEmojiCategoryChips = new ArrayList<TextView>();
  private int mEmojiCategory = EMOJI_CAT_RECENT;
  private boolean mShowing;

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

    LayoutInflater inflater = LayoutInflater.from(ime);
    mRoot = inflater.inflate(R.layout.tool_panel, null);
    mRoot.setVisibility(View.GONE);
    mRoot.setClickable(true);

    mTabs[0] = (TextView) mRoot.findViewById(R.id.tool_tab_clipboard);
    mTabs[1] = (TextView) mRoot.findViewById(R.id.tool_tab_phrases);
    mTabs[2] = (TextView) mRoot.findViewById(R.id.tool_tab_emoji);
    mTabs[3] = (TextView) mRoot.findViewById(R.id.tool_tab_edit);
    mScroll = (ScrollView) mRoot.findViewById(R.id.tool_scroll);
    mContent = (LinearLayout) mRoot.findViewById(R.id.tool_content);
    mEmojiCategoryScroll =
        (HorizontalScrollView) mRoot.findViewById(R.id.tool_emoji_category_scroll);
    mEmojiCategoryBar =
        (LinearLayout) mRoot.findViewById(R.id.tool_emoji_categories);
    buildEmojiCategoryChips();

    ImageView back = (ImageView) mRoot.findViewById(R.id.tool_back);
    back.setColorFilter(mLabelColor);
    back.setOnClickListener(new View.OnClickListener() {
      @Override public void onClick(View v) {
        mIme.dismissToolPanel();
      }
    });

    for (int i = 0; i < mTabs.length; i++) {
      final int tab = i;
      mTabs[i].setOnClickListener(new View.OnClickListener() {
        @Override public void onClick(View v) {
          selectTab(tab);
        }
      });
    }
  }

  /** Returns the page view so the IME can embed it in its input view. */
  public View getView() {
    return mRoot;
  }

  public void show() {
    updateTabs();
    render();
    mScroll.scrollTo(0, 0);
    mShowing = true;
    mRoot.setVisibility(View.VISIBLE);
  }

  /** Opens the panel directly on the requested tab. */
  public void show(int tab) {
    if (tab >= TAB_CLIPBOARD && tab <= TAB_EDIT) {
      mTab = tab;
    }
    show();
  }

  public void hide() {
    mShowing = false;
    mRoot.setVisibility(View.GONE);
  }

  public boolean isShowing() {
    return mShowing;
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
    mEmojiCategoryScroll.setVisibility(TAB_EMOJI == mTab ? View.VISIBLE : View.GONE);
    if (TAB_CLIPBOARD == mTab) {
      buildClipboardTab();
    } else if (TAB_PHRASES == mTab) {
      buildPhrasesTab();
    } else if (TAB_EMOJI == mTab) {
      updateEmojiCategoryChips();
      buildEmojiTab();
    } else {
      buildEditTab();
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
            mIme.dismissToolPanel();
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
          mIme.dismissToolPanel();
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

  private void buildEmojiCategoryChips() {
    mEmojiCategoryBar.removeAllViews();
    mEmojiCategoryChips.clear();
    for (int i = 0; i < EMOJI_CATEGORY_LABELS.length; i++) {
      final int category = i;
      TextView chip = new TextView(mIme);
      chip.setText(EMOJI_CATEGORY_LABELS[i]);
      chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
      chip.setGravity(Gravity.CENTER);
      chip.setSingleLine(true);
      chip.setPadding(dp(12), 0, dp(12), 0);
      chip.setMinHeight(dp(34));
      chip.setBackgroundResource(R.drawable.tool_tab_bg);
      chip.setClickable(true);
      chip.setFocusable(true);
      chip.setOnClickListener(new View.OnClickListener() {
        @Override public void onClick(View v) {
          if (mEmojiCategory == category) return;
          mEmojiCategory = category;
          updateEmojiCategoryChips();
          render();
          mScroll.scrollTo(0, 0);
        }
      });
      LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
          ViewGroup.LayoutParams.WRAP_CONTENT, dp(34));
      if (i > 0) lp.leftMargin = dp(6);
      mEmojiCategoryBar.addView(chip, lp);
      mEmojiCategoryChips.add(chip);
    }
    updateEmojiCategoryChips();
  }

  private void updateEmojiCategoryChips() {
    for (int i = 0; i < mEmojiCategoryChips.size(); i++) {
      boolean selected = i == mEmojiCategory;
      TextView chip = mEmojiCategoryChips.get(i);
      chip.setSelected(selected);
      chip.setTextColor(selected ? mAccentColor : mFootnoteColor);
      chip.setTypeface(selected ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
    }
  }

  private void buildEmojiTab() {
    if (EMOJI_CAT_RECENT == mEmojiCategory) {
      List<String> recent = EmojiHistory.getInstance(mIme).getRecent();
      addSectionLabel(mIme.getString(R.string.tool_emoji_recent));
      if (recent.isEmpty()) {
        addEmptyState(mIme.getString(R.string.tool_emoji_recent_empty));
      } else {
        addGrid(recent, 7, 24f, true);
      }
      return;
    }
    if (EMOJI_CAT_KAOMOJI == mEmojiCategory) {
      addSectionLabel(mIme.getString(R.string.tool_emoji_kaomoji));
      String[] kaomojiArray = mIme.getResources().getStringArray(R.array.kaomoji_list);
      addGrid(new ArrayList<String>(Arrays.asList(kaomojiArray)), 4, 15f, false);
      return;
    }
    int arrayIndex = mEmojiCategory - 1;
    if (arrayIndex < 0 || arrayIndex >= EMOJI_CATEGORY_ARRAYS.length) return;
    addSectionLabel(mIme.getString(EMOJI_CATEGORY_LABELS[mEmojiCategory]));
    String[] emojiArray =
        mIme.getResources().getStringArray(EMOJI_CATEGORY_ARRAYS[arrayIndex]);
    addGrid(new ArrayList<String>(Arrays.asList(emojiArray)), 7, 24f, true);
  }

  // --------------------------------------------------------------------- edit

  private void buildEditTab() {
    addSectionLabel(mIme.getString(R.string.tool_edit_hint));

    addEditRow(
        actionCell(R.string.tool_edit_select_all, new Runnable() {
          @Override public void run() {
            mIme.selectAllText();
          }
        }),
        actionCell(R.string.tool_edit_copy, new Runnable() {
          @Override public void run() {
            mIme.copySelectedText();
          }
        }),
        actionCell(R.string.tool_edit_cut, new Runnable() {
          @Override public void run() {
            mIme.cutSelectedText();
          }
        }));
    addEditRow(
        actionCell(R.string.tool_edit_paste, new Runnable() {
          @Override public void run() {
            mIme.pasteClipboard();
          }
        }),
        actionCell(R.string.tool_edit_cursor_left, new Runnable() {
          @Override public void run() {
            mIme.moveCursorBy(-1);
          }
        }),
        actionCell(R.string.tool_edit_cursor_right, new Runnable() {
          @Override public void run() {
            mIme.moveCursorBy(1);
          }
        }));
    addEditRow(
        actionCell(R.string.tool_edit_delete_word, new Runnable() {
          @Override public void run() {
            mIme.deletePreviousWord();
          }
        }));
  }

  private TextView actionCell(int labelRes, final Runnable action) {
    TextView cell = new TextView(mIme);
    cell.setText(labelRes);
    cell.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
    cell.setTextColor(mLabelColor);
    cell.setGravity(Gravity.CENTER);
    cell.setSingleLine(true);
    cell.setMinHeight(dp(42));
    cell.setPadding(dp(4), 0, dp(4), 0);
    cell.setBackgroundResource(R.drawable.tool_button_bg);
    cell.setClickable(true);
    cell.setFocusable(true);
    cell.setOnClickListener(new View.OnClickListener() {
      @Override public void onClick(View v) {
        action.run();
      }
    });
    return cell;
  }

  private void addEditRow(TextView... cells) {
    LinearLayout row = new LinearLayout(mIme);
    row.setOrientation(LinearLayout.HORIZONTAL);
    row.setLayoutParams(new LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    row.setPadding(0, dp(5), 0, 0);
    for (int i = 0; i < 3; i++) {
      if (i > 0) {
        View spacer = new View(mIme);
        row.addView(spacer, new LinearLayout.LayoutParams(dp(6), 1));
      }
      if (i < cells.length && null != cells[i]) {
        row.addView(cells[i], new LinearLayout.LayoutParams(
            0, dp(42), 1f));
      } else {
        View empty = new View(mIme);
        row.addView(empty, new LinearLayout.LayoutParams(
            0, dp(42), 1f));
      }
    }
    mContent.addView(row);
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
    mIme.dismissToolPanel();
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
