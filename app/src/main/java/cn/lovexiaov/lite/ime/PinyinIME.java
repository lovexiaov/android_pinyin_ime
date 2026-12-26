/*
 * Copyright (C) 2009 The Android Open Source Project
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

package cn.lovexiaov.lite.ime;

import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.res.Configuration;
import android.inputmethodservice.InputMethodService;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.SystemClock;
import android.os.RemoteException;
import android.preference.PreferenceManager;
import android.util.Log;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.View.MeasureSpec;
import android.view.WindowInsets;
import android.view.ViewGroup.LayoutParams;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.CompletionInfo;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

import cn.lovexiaov.lite.ime.common.Environment;
import cn.lovexiaov.lite.ime.common.KeyMapDream;
import cn.lovexiaov.lite.ime.common.SoundManager;
import cn.lovexiaov.lite.ime.setting.Settings;
import cn.lovexiaov.lite.ime.setting.SettingsActivity;
import cn.lovexiaov.lite.ime.skb.SoftKey;
import cn.lovexiaov.lite.ime.ui.CandidatesContainer;
import cn.lovexiaov.lite.ime.ui.ComposingView;
import cn.lovexiaov.lite.ime.ui.SkbContainer;
import cn.lovexiaov.lite.ime.ui.ToolPanel;

import java.util.ArrayList;
import java.util.List;
import java.util.Vector;

/**
 * Main class of the Pinyin input method.
 */
public class PinyinIME extends InputMethodService {
  /**
   * TAG for debug.
   */
  static final String TAG = "PinyinIME";

  /**
   * Soft-key code of the clipboard key. It is larger than any real
   * {@link KeyEvent} code and is handled before the generic key path.
   */
  private static final int KEYCODE_CLIPBOARD = 1000;

  /**
   * If is is true, IME will simulate key events for delete key, and send the
   * events back to the application.
   */
  private static final boolean SIMULATE_KEY_DELETE = true;

  /**
   * Necessary environment configurations like screen size for this IME.
   */
  private Environment mEnvironment;

  /**
   * Used to switch input mode.
   */
  private InputModeSwitcher mInputModeSwitcher;

  /**
   * Soft keyboard container view to host real soft keyboard view.
   */
  private SkbContainer mSkbContainer;

  /**
   * The floating container which contains the composing view. If necessary,
   * some other view like candiates container can also be put here.
   */
  private LinearLayout mFloatingContainer;

  /**
   * View to show the composing string.
   */
  private ComposingView mComposingView;

  /**
   * Window to show the composing string.
   */
  private PopupWindow mFloatingWindow;

  /**
   * Used to show the floating window.
   */
  private PopupTimer mFloatingWindowTimer = new PopupTimer();

  /**
   * View to show candidates list.
   */
  private CandidatesContainer mCandidatesContainer;

  /**
   * Used to notify the input method when the user touch a candidate.
   */
  private ChoiceNotifier mChoiceNotifier;

  /**
   * Used to notify gestures from candidates view.
   */
  private OnGestureListener mGestureListenerCandidates;

  /**
   * The on-screen movement gesture detector for candidates view.
   */
  private GestureDetector mGestureDetectorCandidates;

  /**
   * Option dialog to choose settings and other IMEs.
   */
  private AlertDialog mOptionsDialog;

  /**
   * Connection used to bind the decoding service.
   */
  private PinyinDecoderServiceConnection mPinyinDecoderServiceConnection;

  /**
   * Whether {@link #mPinyinDecoderServiceConnection} is currently bound.
   * Calling unbindService() for a connection that was never bound throws
   * IllegalArgumentException, so we must track this explicitly.
   */
  private boolean mDecoderServiceBound = false;

  /** Local clipboard history, shown by the clipboard key. */
  private ClipboardHistoryManager mClipboardHistory;

  /** Unified tool panel (clipboard / phrases / emoji). */
  private ToolPanel mToolPanel;
  private String mSavedComposingBeforeTool;
  private ImeState mSavedImeStateBeforeTool;

  /** Root of the input view, used to overlay transient hints. */
  private FrameLayout mInputRoot;
  /** Candidate strip + keyboard, hidden while the tool page is open. */
  private LinearLayout mInputView;
  private TextView mHintBanner;
  private static final int HINT_BANNER_DURATION = 1800;
  private int mAppliedOneHandedMode = -1;

  /** Snapshot of text cleared by swiping up on the delete key. */
  private static class DeleteUndoState {
    final String before;
    final String after;

    DeleteUndoState(String before, String after) {
      this.before = before;
      this.after = after;
    }
  }

  private DeleteUndoState mLastCleared;
  private boolean mDeleteGestureHintShown;
  private long mLastClearedTime;

  private static final long USER_DICT_FLUSH_INTERVAL_MS = 30000L;
  private Handler mUserDictFlushHandler;
  private long mLastUserDictFlushTime;

  private final Runnable mUserDictFlushTask = new Runnable() {
    @Override public void run() {
      flushUserDictionary(true);
      if (null != mUserDictFlushHandler) {
        mUserDictFlushHandler.postDelayed(this, USER_DICT_FLUSH_INTERVAL_MS);
      }
    }
  };

  /**
   * The current IME status.
   *
   * @see cn.lovexiaov.lite.ime.PinyinIME.ImeState
   */
  private ImeState mImeState = ImeState.STATE_IDLE;

  /**
   * The decoding information, include spelling(Pinyin) string, decoding
   * result, etc.
   */
  private DecodingInfo mDecInfo = new DecodingInfo();

  /**
   * For English input.
   */
  private EnglishInputProcessor mImEn;

  // receive ringer mode changes
  private BroadcastReceiver mReceiver = new BroadcastReceiver() {
    @Override public void onReceive(Context context, Intent intent) {
      SoundManager.getInstance(context).updateRingerMode();
    }
  };

  private final Runnable mHideHintRunnable = new Runnable() {
    @Override public void run() {
      hideHintBanner();
    }
  };

  @Override public void onCreate() {
    mEnvironment = Environment.getInstance();
    if (mEnvironment.needDebug()) {
      Log.d(TAG, "onCreate.");
    }
    super.onCreate();

    PhraseCandidateMatcher.init(this);
    startPinyinDecoderService();
    mImEn = new EnglishInputProcessor();
    Settings.getInstance(PreferenceManager.getDefaultSharedPreferences(getApplicationContext()));

    mClipboardHistory = ClipboardHistoryManager.getInstance(this);
    mClipboardHistory.startListening();

    mInputModeSwitcher = new InputModeSwitcher(this);
    mChoiceNotifier = new ChoiceNotifier(this);
    mUserDictFlushHandler = new Handler();
    mGestureListenerCandidates = new OnGestureListener(true);
    mGestureDetectorCandidates = new GestureDetector(this, mGestureListenerCandidates);

    mEnvironment.onConfigurationChanged(getResources().getConfiguration(), this);
  }

  @Override public void onDestroy() {
    if (mEnvironment.needDebug()) {
      Log.d(TAG, "onDestroy.");
    }
    if (null != mClipboardHistory) {
      mClipboardHistory.stopListening();
    }
    if (null != mUserDictFlushHandler) {
      mUserDictFlushHandler.removeCallbacks(mUserDictFlushTask);
      mUserDictFlushHandler = null;
    }
    flushUserDictionary(true);
    dismissToolPanel();
    hideHintBanner();
    if (mDecoderServiceBound) {
      unbindService(mPinyinDecoderServiceConnection);
      mDecoderServiceBound = false;
    }
    Settings.releaseInstance();
    super.onDestroy();
  }

  @Override public void onConfigurationChanged(Configuration newConfig) {
    Environment env = Environment.getInstance();
    if (mEnvironment.needDebug()) {
      Log.d(TAG, "onConfigurationChanged");
      Log.d(TAG, "--last config: " + env.getConfiguration().toString());
      Log.d(TAG, "---new config: " + newConfig.toString());
    }
    // We need to change the local environment first so that UI components
    // can get the environment instance to handle size issues. When
    // super.onConfigurationChanged() is called, onCreateCandidatesView()
    // and onCreateInputView() will be executed if necessary.
    env.onConfigurationChanged(newConfig, this);

    // Clear related UI of the previous configuration.
    if (null != mSkbContainer) {
      mSkbContainer.dismissPopups();
      mSkbContainer.refreshSkbLayout();
      mSkbContainer.cancelKeyGesture();
    }
    dismissToolPanel();
    super.onConfigurationChanged(newConfig);
    resetToIdleState(false);
  }

  @Override public boolean onKeyDown(int keyCode, KeyEvent event) {
    if (KeyEvent.KEYCODE_BACK == keyCode && null != mToolPanel && mToolPanel.isShowing()) {
      return true;
    }
    if (processKey(event, 0 != event.getRepeatCount())) return true;
    return super.onKeyDown(keyCode, event);
  }

  @Override public boolean onKeyUp(int keyCode, KeyEvent event) {
    if (KeyEvent.KEYCODE_BACK == keyCode && null != mToolPanel && mToolPanel.isShowing()) {
      dismissToolPanel();
      return true;
    }
    if (processKey(event, true)) return true;
    return super.onKeyUp(keyCode, event);
  }

  private boolean processKey(KeyEvent event, boolean realAction) {
    if (ImeState.STATE_BYPASS == mImeState) return false;
    if (realAction) mLastCleared = null;

    int keyCode = event.getKeyCode();
    // SHIFT-SPACE is used to switch between Chinese and English
    // when HKB is on.
    if (KeyEvent.KEYCODE_SPACE == keyCode && event.isShiftPressed()) {
      if (!realAction) return true;

      updateIcon(mInputModeSwitcher.switchLanguageWithHkb());
      resetToIdleState(false);

      int allMetaState = KeyEvent.META_ALT_ON
          | KeyEvent.META_ALT_LEFT_ON
          | KeyEvent.META_ALT_RIGHT_ON
          | KeyEvent.META_SHIFT_ON
          | KeyEvent.META_SHIFT_LEFT_ON
          | KeyEvent.META_SHIFT_RIGHT_ON
          | KeyEvent.META_SYM_ON;
      getCurrentInputConnection().clearMetaKeyStates(allMetaState);
      return true;
    }

    // If HKB is on to input English, by-pass the key event so that
    // default key listener will handle it.
    if (mInputModeSwitcher.isEnglishWithHkb()) {
      return false;
    }

    if (processFunctionKeys(keyCode, realAction)) {
      return true;
    }

    int keyChar = 0;
    if (keyCode >= KeyEvent.KEYCODE_A && keyCode <= KeyEvent.KEYCODE_Z) {
      keyChar = keyCode - KeyEvent.KEYCODE_A + 'a';
    } else if (keyCode >= KeyEvent.KEYCODE_0 && keyCode <= KeyEvent.KEYCODE_9) {
      keyChar = keyCode - KeyEvent.KEYCODE_0 + '0';
    } else if (keyCode == KeyEvent.KEYCODE_COMMA) {
      keyChar = ',';
    } else if (keyCode == KeyEvent.KEYCODE_PERIOD) {
      keyChar = '.';
    } else if (keyCode == KeyEvent.KEYCODE_SPACE) {
      keyChar = ' ';
    } else if (keyCode == KeyEvent.KEYCODE_APOSTROPHE) {
      keyChar = '\'';
    } else if (keyCode == KeyEvent.KEYCODE_MINUS) {
      keyChar = '-';
    } else if (keyCode == KeyEvent.KEYCODE_PLUS) {
      keyChar = '+';
    }
    if (mInputModeSwitcher.isEnglishWithSkb()) {
      boolean handled = mImEn.processKey(getCurrentInputConnection(), event,
          mInputModeSwitcher.isEnglishUpperCaseWithSkb(), realAction,
          mInputModeSwitcher.isAutoCapitalizeEnabled());
      if (handled && realAction) {
        if (keyCode >= KeyEvent.KEYCODE_A && keyCode <= KeyEvent.KEYCODE_Z
            && mInputModeSwitcher.finishOneShotUpper()) {
          if (null != mSkbContainer) mSkbContainer.updateInputMode();
        }
        syncEnglishSentenceCase();
      }
      return handled;
    } else if (mInputModeSwitcher.isChineseText()) {
      if (mImeState == ImeState.STATE_IDLE || mImeState == ImeState.STATE_APP_COMPLETION) {
        mImeState = ImeState.STATE_IDLE;
        return processStateIdle(keyChar, keyCode, event, realAction);
      } else if (mImeState == ImeState.STATE_INPUT) {
        return processStateInput(keyChar, keyCode, event, realAction);
      } else if (mImeState == ImeState.STATE_PREDICT) {
        return processStatePredict(keyChar, keyCode, event, realAction);
      } else if (mImeState == ImeState.STATE_COMPOSING) {
        return processStateEditComposing(keyChar, keyCode, event, realAction);
      }
    } else if (0 != keyChar) {
      if (realAction) {
        commitResultText(String.valueOf((char) keyChar));
      }
      return true;
    }

    return false;
  }

  /** Refreshes English sentence-start capitalization in the keyboard UI. */
  private void syncEnglishSentenceCase() {
    if (null == mInputModeSwitcher || null == mSkbContainer) return;
    if (mInputModeSwitcher.syncSentenceCase(getCurrentInputConnection())) {
      mSkbContainer.updateInputMode();
    }
  }

  // keyCode can be from both hard key or soft key.
  private boolean processFunctionKeys(int keyCode, boolean realAction) {
    // Back key is used to dismiss all popup UI in a soft keyboard.
    if (keyCode == KeyEvent.KEYCODE_BACK) {
      if (isInputViewShown()) {
        if (mSkbContainer.handleBack(realAction)) return true;
      }
    }

    // Chinese related input is handle separately.
    if (mInputModeSwitcher.isChineseText()) {
      return false;
    }

    if (null != mCandidatesContainer
        && mCandidatesContainer.isShown()
        && !mDecInfo.isCandidatesListEmpty()) {
      if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER) {
        if (!realAction) return true;

        chooseCandidate(-1);
        return true;
      }

      if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
        if (!realAction) return true;
        mCandidatesContainer.activeCurseBackward();
        return true;
      }

      if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
        if (!realAction) return true;
        mCandidatesContainer.activeCurseForward();
        return true;
      }

      if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
        if (!realAction) return true;
        mCandidatesContainer.pageBackward(false, true);
        return true;
      }

      if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
        if (!realAction) return true;
        mCandidatesContainer.pageForward(false, true);
        return true;
      }

      if (keyCode == KeyEvent.KEYCODE_DEL && ImeState.STATE_PREDICT == mImeState) {
        if (!realAction) return true;
        resetToIdleState(false);
        return true;
      }
    } else {
      if (keyCode == KeyEvent.KEYCODE_DEL) {
        if (!realAction) return true;
        if (SIMULATE_KEY_DELETE) {
          simulateKeyEventDownUp(keyCode);
        } else {
          getCurrentInputConnection().deleteSurroundingText(1, 0);
        }
        syncEnglishSentenceCase();
        return true;
      }
      if (keyCode == KeyEvent.KEYCODE_ENTER) {
        if (!realAction) return true;
        sendKeyChar('\n');
        syncEnglishSentenceCase();
        return true;
      }
      if (keyCode == KeyEvent.KEYCODE_SPACE) {
        if (!realAction) return true;
        if (mInputModeSwitcher.isEnglishWithSkb()
            && mInputModeSwitcher.isDoubleSpacePeriodEnabled()
            && mImEn.processDoubleSpacePeriod(getCurrentInputConnection())) {
          syncEnglishSentenceCase();
          return true;
        }
        sendKeyChar(' ');
        syncEnglishSentenceCase();
        return true;
      }
    }

    return false;
  }

  private boolean processStateIdle(int keyChar, int keyCode, KeyEvent event, boolean realAction) {
    // In this status, when user presses keys in [a..z], the status will
    // change to input state.
    if (keyChar >= 'a' && keyChar <= 'z' && !event.isAltPressed()) {
      if (!realAction) return true;
      mDecInfo.addSplChar((char) keyChar, true);
      chooseAndUpdate(-1);
      return true;
    } else if (keyCode == KeyEvent.KEYCODE_DEL) {
      if (!realAction) return true;
      if (SIMULATE_KEY_DELETE) {
        simulateKeyEventDownUp(keyCode);
      } else {
        getCurrentInputConnection().deleteSurroundingText(1, 0);
      }
      return true;
    } else if (keyCode == KeyEvent.KEYCODE_ENTER) {
      if (!realAction) return true;
      sendKeyChar('\n');
      return true;
    } else if (keyCode == KeyEvent.KEYCODE_ALT_LEFT
        || keyCode == KeyEvent.KEYCODE_ALT_RIGHT
        || keyCode == KeyEvent.KEYCODE_SHIFT_LEFT
        || keyCode == KeyEvent.KEYCODE_SHIFT_RIGHT) {
      return true;
    } else if (event.isAltPressed()) {
      char fullwidth_char = KeyMapDream.getChineseLabel(keyCode);
      if (0 != fullwidth_char) {
        if (realAction) {
          String result = String.valueOf(fullwidth_char);
          commitResultText(result);
        }
        return true;
      } else {
        if (keyCode >= KeyEvent.KEYCODE_A && keyCode <= KeyEvent.KEYCODE_Z) {
          return true;
        }
      }
    } else if (keyChar != 0 && keyChar != '\t') {
      if (realAction) {
        if (keyChar == ',' || keyChar == '.') {
          inputCommaPeriod("", keyChar, false, ImeState.STATE_IDLE);
        } else {
          if (0 != keyChar) {
            String result = String.valueOf((char) keyChar);
            commitResultText(result);
          }
        }
      }
      return true;
    }
    return false;
  }

  private boolean processStateInput(int keyChar, int keyCode, KeyEvent event, boolean realAction) {
    // If ALT key is pressed, input alternative key. But if the
    // alternative key is quote key, it will be used for input a splitter
    // in Pinyin string.
    if (event.isAltPressed()) {
      if ('\'' != event.getUnicodeChar(event.getMetaState())) {
        if (realAction) {
          char fullwidth_char = KeyMapDream.getChineseLabel(keyCode);
          if (0 != fullwidth_char) {
            commitResultText(
                mDecInfo.getCurrentFullSent(mCandidatesContainer.getActiveCandiatePos())
                    + String.valueOf(fullwidth_char));
            resetToIdleState(false);
          }
        }
        return true;
      } else {
        keyChar = '\'';
      }
    }

    if (keyChar >= 'a' && keyChar <= 'z'
        || keyChar == '\'' && !mDecInfo.charBeforeCursorIsSeparator()
        || keyCode == KeyEvent.KEYCODE_DEL) {
      if (!realAction) return true;
      return processSurfaceChange(keyChar, keyCode);
    } else if (keyChar == ',' || keyChar == '.') {
      if (!realAction) return true;
      inputCommaPeriod(mDecInfo.getCurrentFullSent(mCandidatesContainer.getActiveCandiatePos()),
          keyChar, true, ImeState.STATE_IDLE);
      return true;
    } else if (keyCode == KeyEvent.KEYCODE_DPAD_UP
        || keyCode == KeyEvent.KEYCODE_DPAD_DOWN
        || keyCode == KeyEvent.KEYCODE_DPAD_LEFT
        || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
      if (!realAction) return true;

      if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
        mCandidatesContainer.activeCurseBackward();
      } else if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
        mCandidatesContainer.activeCurseForward();
      } else if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
        // If it has been the first page, a up key will shift
        // the state to edit composing string.
        if (!mCandidatesContainer.pageBackward(false, true)) {
          mCandidatesContainer.enableActiveHighlight(false);
          changeToStateComposing(true);
          updateComposingText(true);
        }
      } else if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
        mCandidatesContainer.pageForward(false, true);
      }
      return true;
    } else if (keyCode >= KeyEvent.KEYCODE_1 && keyCode <= KeyEvent.KEYCODE_9) {
      if (!realAction) return true;

      int activePos = keyCode - KeyEvent.KEYCODE_1;
      int currentPage = mCandidatesContainer.getCurrentPage();
      if (activePos < mDecInfo.getCurrentPageSize(currentPage)) {
        activePos = activePos + mDecInfo.getCurrentPageStart(currentPage);
        if (activePos >= 0) {
          chooseAndUpdate(activePos);
        }
      }
      return true;
    } else if (keyCode == KeyEvent.KEYCODE_ENTER) {
      if (!realAction) return true;
      if (mInputModeSwitcher.isEnterNoramlState()) {
        commitResultText(mDecInfo.getOriginalSplStr().toString());
        resetToIdleState(false);
      } else {
        commitResultText(mDecInfo.getCurrentFullSent(mCandidatesContainer.getActiveCandiatePos()));
        sendKeyChar('\n');
        resetToIdleState(false);
      }
      return true;
    } else if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_SPACE) {
      if (!realAction) return true;
      chooseCandidate(-1);
      return true;
    } else if (keyCode == KeyEvent.KEYCODE_BACK) {
      if (!realAction) return true;
      resetToIdleState(false);
      requestHideSelf(0);
      return true;
    }
    return false;
  }

  private boolean processStatePredict(int keyChar, int keyCode, KeyEvent event,
      boolean realAction) {
    if (!realAction) return true;

    // If ALT key is pressed, input alternative key.
    if (event.isAltPressed()) {
      char fullwidth_char = KeyMapDream.getChineseLabel(keyCode);
      if (0 != fullwidth_char) {
        String candidate =
            mDecInfo.getCandidate(mCandidatesContainer.getActiveCandiatePos());
        commitResultText((null == candidate ? "" : candidate)
            + String.valueOf(fullwidth_char));
        resetToIdleState(false);
      }
      return true;
    }

    // In this status, when user presses keys in [a..z], the status will
    // change to input state.
    if (keyChar >= 'a' && keyChar <= 'z') {
      changeToStateInput(true);
      mDecInfo.addSplChar((char) keyChar, true);
      chooseAndUpdate(-1);
    } else if (keyChar == ',' || keyChar == '.') {
      inputCommaPeriod("", keyChar, true, ImeState.STATE_IDLE);
    } else if (keyCode == KeyEvent.KEYCODE_DPAD_UP
        || keyCode == KeyEvent.KEYCODE_DPAD_DOWN
        || keyCode == KeyEvent.KEYCODE_DPAD_LEFT
        || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
      if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
        mCandidatesContainer.activeCurseBackward();
      }
      if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
        mCandidatesContainer.activeCurseForward();
      }
      if (keyCode == KeyEvent.KEYCODE_DPAD_UP) {
        mCandidatesContainer.pageBackward(false, true);
      }
      if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
        mCandidatesContainer.pageForward(false, true);
      }
    } else if (keyCode == KeyEvent.KEYCODE_DEL) {
      resetToIdleState(false);
    } else if (keyCode == KeyEvent.KEYCODE_BACK) {
      resetToIdleState(false);
      requestHideSelf(0);
    } else if (keyCode >= KeyEvent.KEYCODE_1 && keyCode <= KeyEvent.KEYCODE_9) {
      int activePos = keyCode - KeyEvent.KEYCODE_1;
      int currentPage = mCandidatesContainer.getCurrentPage();
      if (activePos < mDecInfo.getCurrentPageSize(currentPage)) {
        activePos = activePos + mDecInfo.getCurrentPageStart(currentPage);
        if (activePos >= 0) {
          chooseAndUpdate(activePos);
        }
      }
    } else if (keyCode == KeyEvent.KEYCODE_ENTER) {
      sendKeyChar('\n');
      resetToIdleState(false);
    } else if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_SPACE) {
      chooseCandidate(-1);
    }

    return true;
  }

  private boolean processStateEditComposing(int keyChar, int keyCode, KeyEvent event,
      boolean realAction) {
    if (!realAction) return true;

    ComposingView.ComposingStatus cmpsvStatus = mComposingView.getComposingStatus();

    // If ALT key is pressed, input alternative key. But if the
    // alternative key is quote key, it will be used for input a splitter
    // in Pinyin string.
    if (event.isAltPressed()) {
      if ('\'' != event.getUnicodeChar(event.getMetaState())) {
        char fullwidth_char = KeyMapDream.getChineseLabel(keyCode);
        if (0 != fullwidth_char) {
          String retStr;
          if (ComposingView.ComposingStatus.SHOW_STRING_LOWERCASE == cmpsvStatus) {
            retStr = mDecInfo.getOriginalSplStr().toString();
          } else {
            retStr = mDecInfo.getComposingStr();
          }
          commitResultText(retStr + String.valueOf(fullwidth_char));
          resetToIdleState(false);
        }
        return true;
      } else {
        keyChar = '\'';
      }
    }

    if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
      if (!mDecInfo.selectionFinished()) {
        changeToStateInput(true);
      }
    } else if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT || keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
      mComposingView.moveCursor(keyCode);
    } else if ((keyCode == KeyEvent.KEYCODE_ENTER && mInputModeSwitcher.isEnterNoramlState())
        || keyCode == KeyEvent.KEYCODE_DPAD_CENTER
        || keyCode == KeyEvent.KEYCODE_SPACE) {
      if (ComposingView.ComposingStatus.SHOW_STRING_LOWERCASE == cmpsvStatus) {
        String str = mDecInfo.getOriginalSplStr().toString();
        if (!tryInputRawUnicode(str)) {
          commitResultText(str);
        }
      } else if (ComposingView.ComposingStatus.EDIT_PINYIN == cmpsvStatus) {
        String str = mDecInfo.getComposingStr();
        if (!tryInputRawUnicode(str)) {
          commitResultText(str);
        }
      } else {
        commitResultText(mDecInfo.getComposingStr());
      }
      resetToIdleState(false);
    } else if (keyCode == KeyEvent.KEYCODE_ENTER && !mInputModeSwitcher.isEnterNoramlState()) {
      String retStr;
      if (!mDecInfo.isCandidatesListEmpty()) {
        retStr = mDecInfo.getCurrentFullSent(mCandidatesContainer.getActiveCandiatePos());
      } else {
        retStr = mDecInfo.getComposingStr();
      }
      commitResultText(retStr);
      sendKeyChar('\n');
      resetToIdleState(false);
    } else if (keyCode == KeyEvent.KEYCODE_BACK) {
      resetToIdleState(false);
      requestHideSelf(0);
      return true;
    } else {
      return processSurfaceChange(keyChar, keyCode);
    }
    return true;
  }

  private boolean tryInputRawUnicode(String str) {
    if (str.length() > 7) {
      if (str.substring(0, 7).compareTo("unicode") == 0) {
        try {
          String digitStr = str.substring(7);
          int startPos = 0;
          int radix = 10;
          if (digitStr.length() > 2 && digitStr.charAt(0) == '0' && digitStr.charAt(1) == 'x') {
            startPos = 2;
            radix = 16;
          }
          digitStr = digitStr.substring(startPos);
          int unicode = Integer.parseInt(digitStr, radix);
          if (unicode > 0) {
            char low = (char) (unicode & 0x0000ffff);
            char high = (char) ((unicode & 0xffff0000) >> 16);
            commitResultText(String.valueOf(low));
            if (0 != high) {
              commitResultText(String.valueOf(high));
            }
          }
          return true;
        } catch (NumberFormatException e) {
          return false;
        }
      } else if (str.substring(str.length() - 7, str.length()).compareTo("unicode") == 0) {
        String resultStr = "";
        for (int pos = 0; pos < str.length() - 7; pos++) {
          if (pos > 0) {
            resultStr += " ";
          }

          resultStr += "0x" + Integer.toHexString(str.charAt(pos));
        }
        commitResultText(String.valueOf(resultStr));
        return true;
      }
    }
    return false;
  }

  private boolean processSurfaceChange(int keyChar, int keyCode) {
    if (mDecInfo.isSplStrFull() && KeyEvent.KEYCODE_DEL != keyCode) {
      return true;
    }

    if ((keyChar >= 'a' && keyChar <= 'z')
        || (keyChar == '\'' && !mDecInfo.charBeforeCursorIsSeparator())
        || (((keyChar >= '0' && keyChar <= '9') || keyChar == ' ')
        && ImeState.STATE_COMPOSING == mImeState)) {
      mDecInfo.addSplChar((char) keyChar, false);
      chooseAndUpdate(-1);
    } else if (keyCode == KeyEvent.KEYCODE_DEL) {
      mDecInfo.prepareDeleteBeforeCursor();
      chooseAndUpdate(-1);
    }
    return true;
  }

  private void changeToStateComposing(boolean updateUi) {
    mImeState = ImeState.STATE_COMPOSING;
    if (!updateUi) return;

    if (null != mSkbContainer && mSkbContainer.isShown()) {
      mSkbContainer.toggleCandidateMode(true);
    }
  }

  private void changeToStateInput(boolean updateUi) {
    mImeState = ImeState.STATE_INPUT;
    if (!updateUi) return;

    if (null != mSkbContainer && mSkbContainer.isShown()) {
      mSkbContainer.toggleCandidateMode(true);
    }
    showCandidateWindow(true);
  }

  private void simulateKeyEventDownUp(int keyCode) {
    InputConnection ic = getCurrentInputConnection();
    if (null == ic) return;

    ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, keyCode));
    ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, keyCode));
  }

  private void commitResultText(String resultText) {
    InputConnection ic = getCurrentInputConnection();
    if (null != ic) ic.commitText(resultText, 1);
    if (null != mComposingView) {
      mComposingView.setVisibility(View.INVISIBLE);
      mComposingView.invalidate();
    }
  }

  private void updateComposingText(boolean visible) {
    if (!visible) {
      mComposingView.setVisibility(View.INVISIBLE);
    } else {
      mComposingView.setDecodingInfo(mDecInfo, mImeState);
      mComposingView.setVisibility(View.VISIBLE);
    }
    mComposingView.invalidate();
  }

  private void inputCommaPeriod(String preEdit, int keyChar, boolean dismissCandWindow,
      ImeState nextState) {
    if (keyChar == ',') {
      preEdit += '\uff0c';
    } else if (keyChar == '.') {
      preEdit += '\u3002';
    } else {
      return;
    }
    commitResultText(preEdit);
    if (dismissCandWindow) resetCandidateWindow();
    mImeState = nextState;
  }

  private void resetToIdleState(boolean resetInlineText) {
    if (ImeState.STATE_IDLE == mImeState) {
      updateCandidatesVisibility();
      return;
    }

    removePhraseCandidates();
    mImeState = ImeState.STATE_IDLE;
    mDecInfo.reset();

    if (null != mComposingView) mComposingView.reset();
    if (resetInlineText) commitResultText("");
    resetCandidateWindow();
    updateCandidatesVisibility();
  }

  private void chooseAndUpdate(int candId) {
    if (!mInputModeSwitcher.isChineseText()) {
      String choice = mDecInfo.getCandidate(candId);
      if (null != choice) {
        commitResultText(choice);
      }
      resetToIdleState(false);
      return;
    }

    if (ImeState.STATE_PREDICT != mImeState) {
      // Get result candidate list, if choice_id < 0, do a new decoding.
      // If choice_id >=0, select the candidate, and get the new candidate
      // list.
      mDecInfo.chooseDecodingCandidate(candId);
      if (candId >= 0) {
        // Selecting a candidate may update the learned user dictionary.
        flushUserDictionary(false);
      }
    } else {
      // Choose a prediction item.
      mDecInfo.choosePredictChoice(candId);
    }

    if (mDecInfo.getComposingStr().length() > 0) {
      String resultStr;
      resultStr = mDecInfo.getComposingStrActivePart();

      // choiceId >= 0 means user finishes a choice selection.
      if (candId >= 0 && mDecInfo.canDoPrediction()) {
        commitResultText(resultStr);
        // When the strip is set to collapse while idle, skip the invisible
        // prediction state so the next space/key behaves like plain idle.
        if (Settings.isAutoCollapseCandidates(this)) {
          resetToIdleState(false);
          return;
        }
        mImeState = ImeState.STATE_PREDICT;
        if (null != mSkbContainer && mSkbContainer.isShown()) {
          mSkbContainer.toggleCandidateMode(false);
        }
        // Try to get the prediction list.
        if (Settings.getPrediction()) {
          InputConnection ic = getCurrentInputConnection();
          if (null != ic) {
            CharSequence cs = ic.getTextBeforeCursor(3, 0);
            if (null != cs) {
              mDecInfo.preparePredicts(cs);
            }
          }
        } else {
          mDecInfo.resetCandidates();
        }

        if (mDecInfo.mCandidatesList.size() > 0) {
          showCandidateWindow(false);
        } else {
          resetToIdleState(false);
        }
      } else {
        if (ImeState.STATE_IDLE == mImeState) {
          if (mDecInfo.getSplStrDecodedLen() == 0) {
            changeToStateComposing(true);
          } else {
            changeToStateInput(true);
          }
        } else {
          if (mDecInfo.selectionFinished()) {
            changeToStateComposing(true);
          }
        }
        showCandidateWindow(true);
      }
    } else {
      resetToIdleState(false);
    }
  }

  // If activeCandNo is less than 0, get the current active candidate number
  // from candidate view, otherwise use activeCandNo.
  private void chooseCandidate(int activeCandNo) {
    if (activeCandNo < 0) {
      activeCandNo = mCandidatesContainer.getActiveCandiatePos();
    }
    if (activeCandNo >= 0) {
      chooseAndUpdate(activeCandNo);
    }
  }

  private boolean startPinyinDecoderService() {
    if (null == mDecInfo.mIPinyinDecoderService) {
      Intent serviceIntent = new Intent();
      serviceIntent.setClass(this, PinyinDecoderService.class);

      if (null == mPinyinDecoderServiceConnection) {
        mPinyinDecoderServiceConnection = new PinyinDecoderServiceConnection();
      }

      // Bind service
      if (bindService(serviceIntent, mPinyinDecoderServiceConnection, Context.BIND_AUTO_CREATE)) {
        mDecoderServiceBound = true;
        return true;
      } else {
        return false;
      }
    }
    return true;
  }

  /**
   * Creates the candidates strip. It is embedded at the top of the input view
   * instead of being returned from onCreateCandidatesView(): since Android 16
   * (API 36) the framework no longer keeps that legacy candidates frame in
   * sync with setCandidatesViewShown(), so the strip stays invisible unless
   * its internal frame is patched. Owning the layout keeps the strip and the
   * keyboard in the same view, which is also what modern IMEs do.
   */
  private void createCandidatesView() {
    if (mEnvironment.needDebug()) {
      Log.d(TAG, "createCandidatesView.");
    }

    LayoutInflater inflater = getLayoutInflater();
    // Inflate the floating container view
    mFloatingContainer = (LinearLayout) inflater.inflate(R.layout.floating_container, null);

    // The first child is the composing view.
    mComposingView = (ComposingView) mFloatingContainer.getChildAt(0);

    mCandidatesContainer =
        (CandidatesContainer) inflater.inflate(R.layout.candidates_container, null);

    // Candidates highlight inline when pressed; no floating balloon is used.
    mCandidatesContainer.initialize(mChoiceNotifier, mGestureDetectorCandidates);
    mCandidatesContainer.setQuickActionListener(new CandidatesContainer.QuickActionListener() {
      @Override public void onQuickAction(int action) {
        switch (action) {
          case CandidatesContainer.QUICK_CLIPBOARD:
            showToolPanel(ToolPanel.TAB_CLIPBOARD);
            break;
          case CandidatesContainer.QUICK_PHRASES:
            showToolPanel(ToolPanel.TAB_PHRASES);
            break;
          case CandidatesContainer.QUICK_EMOJI:
            if (!mInputModeSwitcher.blocksLanguageAndSmiley()) {
              showToolPanel(ToolPanel.TAB_EMOJI);
            }
            break;
          case CandidatesContainer.QUICK_SETTINGS:
            launchSettings();
            break;
          case CandidatesContainer.QUICK_TOOLS:
            showToolPanel();
            break;
        }
      }
    });

    // The floating window
    if (null != mFloatingWindow && mFloatingWindow.isShowing()) {
      mFloatingWindowTimer.cancelShowing();
      mFloatingWindow.dismiss();
    }
    mFloatingWindow = new PopupWindow(this);
    mFloatingWindow.setClippingEnabled(false);
    mFloatingWindow.setBackgroundDrawable(null);
    mFloatingWindow.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);
    mFloatingWindow.setContentView(mFloatingContainer);
  }

  public void responseSoftKeyEvent(SoftKey sKey) {
    if (null == sKey) return;

    InputConnection ic = getCurrentInputConnection();
    if (ic == null) return;

    mLastCleared = null;
    int keyCode = sKey.getKeyCode();
    if (KeyEvent.KEYCODE_DEL == keyCode && !mDeleteGestureHintShown) {
      mDeleteGestureHintShown = true;
      showHintBanner(R.string.hint_delete_gesture);
    }
    if (KEYCODE_CLIPBOARD == keyCode) {
      showToolPanel();
      return;
    }
    if (InputModeSwitcher.USERDEF_KEYCODE_NUMPAD_7 == keyCode
        || InputModeSwitcher.USERDEF_KEYCODE_SYMPAGE_8 == keyCode) {
      updateIcon(mInputModeSwitcher.switchModeForUserKey(keyCode));
      resetToIdleState(false);
      mSkbContainer.updateInputMode();
      updateCandidatesVisibility();
      syncEnglishSentenceCase();
      return;
    }
    // The bottom-row smiley key opens the emoji panel directly. Sensitive
    // fields block it, and the legacy kaomoji layout still uses -6 to exit.
    if (InputModeSwitcher.USERDEF_KEYCODE_SMILEY_6 == keyCode
        && !mInputModeSwitcher.isSmileyWithSkb()) {
      if (!mInputModeSwitcher.blocksLanguageAndSmiley()) {
        showToolPanel(ToolPanel.TAB_EMOJI);
      }
      return;
    }
    // Process some general keys, including KEYCODE_DEL, KEYCODE_SPACE,
    // KEYCODE_ENTER and KEYCODE_DPAD_CENTER.
    if (sKey.isKeyCodeKey()) {
      if (processFunctionKeys(keyCode, true)) return;
    }

    if (sKey.isUserDefKey()) {
      updateIcon(mInputModeSwitcher.switchModeForUserKey(keyCode));
      resetToIdleState(false);
      mSkbContainer.updateInputMode();
      updateCandidatesVisibility();
      syncEnglishSentenceCase();
    } else {
      if (sKey.isKeyCodeKey()) {
        KeyEvent eDown = new KeyEvent(0, 0, KeyEvent.ACTION_DOWN, keyCode, 0, 0, 0, 0,
            KeyEvent.FLAG_SOFT_KEYBOARD);
        KeyEvent eUp = new KeyEvent(0, 0, KeyEvent.ACTION_UP, keyCode, 0, 0, 0, 0,
            KeyEvent.FLAG_SOFT_KEYBOARD);

        onKeyDown(keyCode, eDown);
        onKeyUp(keyCode, eUp);
      } else if (sKey.isUniStrKey()) {
        boolean kUsed = false;
        String keyLabel = sKey.getKeyLabel();
        if (mInputModeSwitcher.isChineseTextWithSkb() && (ImeState.STATE_INPUT == mImeState
            || ImeState.STATE_COMPOSING == mImeState)) {
          if (mDecInfo.length() > 0 && keyLabel.length() == 1 && keyLabel.charAt(0) == '\'') {
            processSurfaceChange('\'', 0);
            kUsed = true;
          }
        }
        if (!kUsed) {
          if (ImeState.STATE_INPUT == mImeState) {
            commitResultText(
                mDecInfo.getCurrentFullSent(mCandidatesContainer.getActiveCandiatePos()));
          } else if (ImeState.STATE_COMPOSING == mImeState) {
            commitResultText(mDecInfo.getComposingStr());
          }
          commitResultText(keyLabel);
          resetToIdleState(false);
        }
      }

      // If the current soft keyboard is not sticky, IME needs to go
      // back to the previous soft keyboard automatically.
      if (!mSkbContainer.isCurrentSkbSticky()) {
        updateIcon(mInputModeSwitcher.requestBackToPreviousSkb());
        resetToIdleState(false);
        mSkbContainer.updateInputMode();
        syncEnglishSentenceCase();
      }
    }
  }

  /**
   * Commits the secondary character selected by swiping up on a key. When
   * Chinese text is still being composed, the current sentence is committed
   * first so the secondary character is appended instead of lost.
   */
  public void responseSwipeUpText(String text) {
    if (null == text || text.length() == 0) return;
    if (null != mInputModeSwitcher && mInputModeSwitcher.isChineseTextWithSkb()
        && null != mDecInfo) {
      if (ImeState.STATE_INPUT == mImeState) {
        int active = null == mCandidatesContainer
            ? 0 : mCandidatesContainer.getActiveCandiatePos();
        commitResultText(mDecInfo.getCurrentFullSent(active));
      } else if (ImeState.STATE_COMPOSING == mImeState) {
        commitResultText(mDecInfo.getComposingStr());
      }
    }
    commitResultText(text);
    resetToIdleState(false);
    syncEnglishSentenceCase();
  }

  /** Long-press or swipe-up on Shift toggles English caps lock. */
  public void toggleShiftCapsFromGesture() {
    if (null == mInputModeSwitcher) return;
    if (mInputModeSwitcher.toggleCapsLock() && null != mSkbContainer) {
      mSkbContainer.updateInputMode();
    }
  }

  private void showCandidateWindow(boolean showComposingView) {
    if (mEnvironment.needDebug()) {
      Log.d(TAG, "Candidates window is shown. Parent = " + mCandidatesContainer);
    }

    injectPhraseCandidates();

    updateCandidatesVisibility();
    if (null != mSkbContainer) mSkbContainer.requestLayout();

    if (null == mCandidatesContainer) {
      resetToIdleState(false);
      return;
    }

    updateComposingText(showComposingView);
    mCandidatesContainer.showCandidates(mDecInfo, ImeState.STATE_COMPOSING != mImeState);
    mFloatingWindowTimer.postShowFloatingWindow();
  }

  private void dismissCandidateWindow() {
    if (mEnvironment.needDebug()) {
      Log.d(TAG, "Candidates window is to be dismissed");
    }
    if (null == mCandidatesContainer) return;
    try {
      mFloatingWindowTimer.cancelShowing();
      mFloatingWindow.dismiss();
    } catch (Exception e) {
      Log.e(TAG, "Fail to show the PopupWindow.");
    }

    if (null != mSkbContainer && mSkbContainer.isShown()) {
      mSkbContainer.toggleCandidateMode(false);
    }
  }

  private void resetCandidateWindow() {
    if (mEnvironment.needDebug()) {
      Log.d(TAG, "Candidates window is to be reset");
    }
    if (null == mCandidatesContainer) return;
    try {
      mFloatingWindowTimer.cancelShowing();
      mFloatingWindow.dismiss();
    } catch (Exception e) {
      Log.e(TAG, "Fail to show the PopupWindow.");
    }

    if (null != mSkbContainer && mSkbContainer.isShown()) {
      mSkbContainer.toggleCandidateMode(false);
    }

    mDecInfo.resetCandidates();

    if (null != mCandidatesContainer) {
      // Redraw an empty strip; there is no framework candidates view to hide.
      mCandidatesContainer.showCandidates(mDecInfo, false);
    }
    updateCandidatesVisibility();
  }

  /**
   * The top strip always has something useful to show: Pinyin candidates
   * while composing, or quick shortcuts (clipboard / phrases / emoji /
   * settings) when the candidate list is empty. Users who prefer maximum
   * space can opt into hiding the strip while idle.
   */
  private void updateCandidatesVisibility() {
    if (null == mCandidatesContainer || null == mInputModeSwitcher) return;
    boolean idle = ImeState.STATE_IDLE == mImeState && mDecInfo.length() == 0;
    boolean collapseIdle = Settings.isAutoCollapseCandidates(this) && idle;
    boolean modeHidden = !mInputModeSwitcher.shouldShowCandidatesStrip();
    int target = (collapseIdle || modeHidden) ? View.GONE : View.VISIBLE;
    if (mCandidatesContainer.getVisibility() != target) {
      mCandidatesContainer.setVisibility(target);
    }
    if (View.VISIBLE == target && idle) {
      mCandidatesContainer.showQuickBar();
    }
  }

  private void updateIcon(int iconId) {
    if (iconId > 0) {
      showStatusIcon(iconId);
    } else {
      hideStatusIcon();
    }
  }

  @Override public View onCreateInputView() {
    if (mEnvironment.needDebug()) {
      Log.d(TAG, "onCreateInputView.");
    }
    LayoutInflater inflater = getLayoutInflater();
    mSkbContainer = (SkbContainer) inflater.inflate(R.layout.skb_container, null);
    mSkbContainer.setService(this);
    mSkbContainer.setInputModeSwitcher(mInputModeSwitcher);

    createCandidatesView();

    // Candidates strip on top, keyboard below. Everything lives in the input
    // view so that layout and touch coordinates always agree.
    final LinearLayout inputView = new LinearLayout(this);
    mInputView = inputView;
    inputView.setOrientation(LinearLayout.VERTICAL);
    inputView.setBackgroundColor(getResources().getColor(R.color.keyboard_background));
    inputView.addView(mCandidatesContainer, new LinearLayout.LayoutParams(
        LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
    inputView.addView(mSkbContainer, new LinearLayout.LayoutParams(
        LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
    mCandidatesContainer.showQuickBar();
    applyOneHandedMode();
    updateCandidatesVisibility();

    mInputRoot = new FrameLayout(this);
    mInputRoot.addView(inputView, new FrameLayout.LayoutParams(
        LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

    mToolPanel = new ToolPanel(this);
    mInputRoot.addView(mToolPanel.getView(), new FrameLayout.LayoutParams(
        LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

    mHintBanner = new TextView(this);
    mHintBanner.setBackgroundResource(R.drawable.hint_banner_bg);
    mHintBanner.setTextColor(getResources().getColor(R.color.label_color));
    mHintBanner.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
    mHintBanner.setPadding(dp(14), dp(8), dp(14), dp(8));
    mHintBanner.setVisibility(View.GONE);
    FrameLayout.LayoutParams bannerLp = new FrameLayout.LayoutParams(
        LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT,
        Gravity.TOP | Gravity.CENTER_HORIZONTAL);
    bannerLp.topMargin = dp(8);
    mInputRoot.addView(mHintBanner, bannerLp);

    // The inset must be claimed on the root input view so the system gesture
    // navigation bar reserves its own space below the keyboard/tool panel
    // instead of overlapping the bottom key row.
    applyBottomInsetPadding(mInputRoot);
    return mInputRoot;
  }

  /** Applies the one-handed keyboard width and side alignment. */
  private void applyOneHandedMode() {
    if (null == mSkbContainer || null == mInputView) return;
    int mode = Settings.getOneHandedMode(this);
    boolean changed = mode != mAppliedOneHandedMode;
    mAppliedOneHandedMode = mode;
    mSkbContainer.setOneHandedMode(mode);
    mInputView.setGravity(Settings.ONE_HANDED_RIGHT == mode ? Gravity.RIGHT : Gravity.LEFT);
    if (changed && mSkbContainer.getWidth() > 0) {
      mSkbContainer.refreshSkbLayout();
    }
  }

  @Override public void onComputeInsets(Insets outInsets) {
    super.onComputeInsets(outInsets);
    // Keep touchable content (keyboard/tool panel) above the system gesture
    // navigation bar on Android 10+ edge-to-edge devices. Without this, the
    // bottom key row and the IME switcher button can overlap the nav bar.
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && null != mInputRoot) {
      outInsets.contentTopInsets = outInsets.visibleTopInsets;
      outInsets.touchableInsets = InputMethodService.Insets.TOUCHABLE_INSETS_CONTENT;
      int bottom = mInputRoot.getHeight() - mInputRoot.getPaddingBottom();
      outInsets.touchableRegion.set(0, outInsets.contentTopInsets,
          mInputRoot.getWidth(), Math.max(outInsets.contentTopInsets, bottom));
    }
  }

  /**
   * Used for HKB with no keyboard view.
   */
  @Override public void onStartInput(EditorInfo editorInfo, boolean restarting) {
    if (mEnvironment.needDebug()) {
      Log.d(TAG, "onStartInput "
          + " ccontentType: "
          + String.valueOf(editorInfo.inputType)
          + " Restarting:"
          + String.valueOf(restarting));
    }
    updateIcon(mInputModeSwitcher.requestInputWithHkb(editorInfo));
    mLastCleared = null;
    dismissToolPanel();
    resetToIdleState(false);
  }

  @Override public void onStartInputView(EditorInfo editorInfo, boolean restarting) {
    if (mEnvironment.needDebug()) {
      Log.d(TAG, "onStartInputView "
          + " contentType: "
          + String.valueOf(editorInfo.inputType)
          + " Restarting:"
          + String.valueOf(restarting));
    }
    updateIcon(mInputModeSwitcher.requestInputWithSkb(editorInfo));
    mLastCleared = null;
    dismissToolPanel();
    hideHintBanner();
    if (null != mSkbContainer) {
      mSkbContainer.cancelKeyGesture();
      if (mEnvironment.reloadKeyboardHeight(this)) {
        mSkbContainer.refreshSkbLayout();
      }
      applyOneHandedMode();
      mSkbContainer.updateInputMode();
    }
    syncEnglishSentenceCase();
    scheduleUserDictionaryFlush();
    resetToIdleState(false);
    updateCandidatesVisibility();
    if (null != mClipboardHistory) {
      // Pick up whatever was copied while this IME was in the background.
      mClipboardHistory.captureCurrent();
    }
  }

  /** Forces an immediate flush; safe to call even if the decoder is absent. */
  private void flushUserDictionary(boolean force) {
    if (null == mDecInfo || null == mDecInfo.mIPinyinDecoderService) return;
    long now = SystemClock.uptimeMillis();
    if (!force && now - mLastUserDictFlushTime < USER_DICT_FLUSH_INTERVAL_MS) return;
    try {
      mDecInfo.mIPinyinDecoderService.imFlushCache();
      mLastUserDictFlushTime = now;
    } catch (RemoteException e) {
      Log.w(TAG, "Unable to flush user dictionary", e);
    }
  }

  private void scheduleUserDictionaryFlush() {
    if (null == mUserDictFlushHandler) mUserDictFlushHandler = new Handler();
    mUserDictFlushHandler.removeCallbacks(mUserDictFlushTask);
    mUserDictFlushHandler.postDelayed(mUserDictFlushTask, USER_DICT_FLUSH_INTERVAL_MS);
  }

  private void cancelUserDictionaryFlush() {
    if (null != mUserDictFlushHandler) {
      mUserDictFlushHandler.removeCallbacks(mUserDictFlushTask);
    }
  }

  @Override public void onFinishInputView(boolean finishingInput) {
    if (mEnvironment.needDebug()) {
      Log.d(TAG, "onFinishInputView.");
    }
    cancelUserDictionaryFlush();
    flushUserDictionary(true);
    mLastCleared = null;
    dismissToolPanel();
    hideHintBanner();
    if (null != mSkbContainer) mSkbContainer.cancelKeyGesture();
    resetToIdleState(false);
    super.onFinishInputView(finishingInput);
  }

  @Override public void onFinishInput() {
    if (mEnvironment.needDebug()) {
      Log.d(TAG, "onFinishInput.");
    }
    cancelUserDictionaryFlush();
    flushUserDictionary(true);
    mLastCleared = null;
    dismissToolPanel();
    hideHintBanner();
    if (null != mSkbContainer) mSkbContainer.cancelKeyGesture();
    resetToIdleState(false);
    super.onFinishInput();
  }

  @Override public void onUpdateSelection(int oldSelStart, int oldSelEnd, int newSelStart,
      int newSelEnd, int candidatesStart, int candidatesEnd) {
    super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd,
        candidatesStart, candidatesEnd);
    boolean selectionChanged = oldSelStart != newSelStart || oldSelEnd != newSelEnd;
    if (!selectionChanged) return;

    // The app changed the cursor or cleared its field. Our composing state is
    // drawn in a popup instead of inline, so nothing would otherwise notify
    // us and the stale pinyin would leak into the next edit.
    if (ImeState.STATE_INPUT == mImeState || ImeState.STATE_COMPOSING == mImeState
        || ImeState.STATE_APP_COMPLETION == mImeState) {
      resetToIdleState(false);
      updateCandidatesVisibility();
    }
    syncEnglishSentenceCase();
    if (null != mLastCleared
        && SystemClock.uptimeMillis() - mLastClearedTime > 250) {
      mLastCleared = null;
    }
  }

  @Override public void onDisplayCompletions(CompletionInfo[] completions) {
    if (!isFullscreenMode()) return;
    if (null == completions || completions.length <= 0) return;
    if (null == mSkbContainer || !mSkbContainer.isShown()) return;

    if (!mInputModeSwitcher.isChineseText()
        || ImeState.STATE_IDLE == mImeState
        || ImeState.STATE_PREDICT == mImeState) {
      mImeState = ImeState.STATE_APP_COMPLETION;
      mDecInfo.prepareAppCompletions(completions);
      showCandidateWindow(false);
    }
  }

  /** Shows pin / remove actions for a long-pressed candidate. */
  private void showCandidateLongPressMenu(final int choiceId) {
    if (null == mDecInfo || choiceId < 0 || choiceId >= mDecInfo.mCandidatesList.size()) return;
    final String candidate = mDecInfo.getCandidate(choiceId);
    if (null == candidate || candidate.length() == 0) return;
    // Rime-style "以词定字": for multi-character candidates offer to commit
    // just the first or last character (useful for rare characters).
    final boolean canPickChar = candidate.length() >= 2;
    List<CharSequence> items = new ArrayList<CharSequence>();
    if (canPickChar) {
      items.add(getString(R.string.candidate_first_char,
          String.valueOf(candidate.charAt(0))));
      items.add(getString(R.string.candidate_last_char,
          String.valueOf(candidate.charAt(candidate.length() - 1))));
    }
    final int base = items.size();
    items.add(getString(R.string.candidate_pin_first));
    items.add(getString(R.string.candidate_remove));
    AlertDialog.Builder builder = new AlertDialog.Builder(this);
    builder.setTitle(getString(R.string.candidate_pin_title) + "：" + candidate);
    builder.setItems(items.toArray(new CharSequence[items.size()]),
        new DialogInterface.OnClickListener() {
          @Override public void onClick(DialogInterface dialog, int which) {
            dialog.dismiss();
            if (canPickChar && which == 0) {
              mPhraseCandidateCount = 0;
              commitResultText(String.valueOf(candidate.charAt(0)));
              resetToIdleState(false);
            } else if (canPickChar && which == 1) {
              mPhraseCandidateCount = 0;
              commitResultText(String.valueOf(candidate.charAt(candidate.length() - 1)));
              resetToIdleState(false);
            } else if (which - base == 0) {
              pinCandidate(choiceId);
            } else {
              removeCandidate(choiceId);
            }
          }
        });
    builder.setNegativeButton(android.R.string.cancel, null);
    showDialogWithImeToken(builder);
  }

  private void showDialogWithImeToken(AlertDialog.Builder builder) {
    AlertDialog dialog = builder.create();
    if (null != mSkbContainer && dialog.getWindow() != null) {
      WindowManager.LayoutParams lp = dialog.getWindow().getAttributes();
      lp.token = mSkbContainer.getWindowToken();
      lp.type = WindowManager.LayoutParams.TYPE_APPLICATION_ATTACHED_DIALOG;
      dialog.getWindow().setAttributes(lp);
      dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
    }
    dialog.show();
  }

  private void pinCandidate(int choiceId) {
    if (null == mDecInfo || null == mDecInfo.mIPinyinDecoderService) return;
    try {
      if (mDecInfo.mIPinyinDecoderService.imPinCandidateLemma(choiceId)) {
        showHintBanner(R.string.hint_candidate_pinned);
        flushUserDictionary(true);
        mDecInfo.resetCandidates();
        if (mDecInfo.length() > 0) {
          mDecInfo.chooseDecodingCandidate(-1);
          showCandidateWindow(true);
        }
      } else {
        showHintBanner("该词尚不在个人词库中，先选一次即可置顶");
      }
    } catch (RemoteException e) {
      Log.w(TAG, "Unable to pin candidate", e);
    }
  }

  private void removeCandidate(int choiceId) {
    if (null == mDecInfo || null == mDecInfo.mIPinyinDecoderService) return;
    try {
      if (mDecInfo.mIPinyinDecoderService.imRemoveCandidateLemma(choiceId)) {
        showHintBanner(R.string.hint_candidate_removed);
        flushUserDictionary(true);
        mDecInfo.resetCandidates();
        if (mDecInfo.length() > 0) {
          mDecInfo.chooseDecodingCandidate(-1);
          showCandidateWindow(true);
        }
      } else {
        showHintBanner("无法删除系统内置词");
      }
    } catch (RemoteException e) {
      Log.w(TAG, "Unable to remove candidate", e);
    }
  }

  /** Inject phrase hits at the front of the candidate row for quick commit. */
  private void injectPhraseCandidates() {
    removePhraseCandidates();
    if (null == mDecInfo || ImeState.STATE_IDLE == mImeState
        || ImeState.STATE_PREDICT == mImeState
        || ImeState.STATE_APP_COMPLETION == mImeState) return;
    // Use the raw typed surface so quick codes like "r1234" (not valid Pinyin)
    // are still matched. The decoded composing string is only used for
    // phrase/Pinyin hits when the decoder actually produced candidates.
    String raw = mDecInfo.getOriginalSplStr().toString();
    String composing = mDecInfo.getComposingStr();
    if (raw.length() < 2) return;
    List<String> hits = new java.util.ArrayList<String>();
    String quick = QuickRuleTranslator.translate(raw);
    if (null != quick) hits.add(quick);
    String phraseKey = composing != null && composing.length() > 0 ? composing : raw;
    hits.addAll(PhraseCandidateMatcher.match(
        PhraseStore.getInstance(this).getPhrases(), phraseKey));
    if (hits.isEmpty()) return;
    int limit = Math.min(hits.size(), PhraseCandidateMatcher.MAX_HITS);
    for (int i = limit - 1; i >= 0; i--) {
      mDecInfo.mCandidatesList.add(0, hits.get(i));
    }
    mPhraseCandidateCount = limit;
    mDecInfo.mTotalChoicesNum += limit;
    // Shift page boundaries so the injected items appear on page 0.
    for (int i = 0; i < mDecInfo.mPageStart.size(); i++) {
      mDecInfo.mPageStart.set(i, mDecInfo.mPageStart.get(i) + limit);
    }
    mDecInfo.mPageStart.set(0, 0);
  }

  /** Removes previously injected phrase candidates before a new decode. */
  private void removePhraseCandidates() {
    if (mPhraseCandidateCount <= 0 || null == mDecInfo) return;
    for (int i = 0; i < mPhraseCandidateCount; i++) {
      if (!mDecInfo.mCandidatesList.isEmpty()) mDecInfo.mCandidatesList.remove(0);
    }
    mDecInfo.mTotalChoicesNum = Math.max(0, mDecInfo.mTotalChoicesNum - mPhraseCandidateCount);
    for (int i = 0; i < mDecInfo.mPageStart.size(); i++) {
      mDecInfo.mPageStart.set(i, Math.max(0, mDecInfo.mPageStart.get(i) - mPhraseCandidateCount));
    }
    mPhraseCandidateCount = 0;
  }

  private int mPhraseCandidateCount;

  private void onChoiceTouched(int activeCandNo) {
    if (activeCandNo >= 0 && activeCandNo < mPhraseCandidateCount
        && null != mDecInfo && activeCandNo < mDecInfo.mCandidatesList.size()) {
      String phrase = mDecInfo.getCandidate(activeCandNo);
      if (null != phrase) {
        mPhraseCandidateCount = 0;
        commitResultText(phrase);
        resetToIdleState(false);
        return;
      }
    }
    if (mImeState == ImeState.STATE_COMPOSING) {
      changeToStateInput(true);
    } else if (mImeState == ImeState.STATE_INPUT || mImeState == ImeState.STATE_PREDICT) {
      chooseCandidate(activeCandNo);
    } else if (mImeState == ImeState.STATE_APP_COMPLETION) {
      if (null != mDecInfo.mAppCompletions
          && activeCandNo >= 0
          && activeCandNo < mDecInfo.mAppCompletions.length) {
        CompletionInfo ci = mDecInfo.mAppCompletions[activeCandNo];
        if (null != ci) {
          InputConnection ic = getCurrentInputConnection();
          ic.commitCompletion(ci);
        }
      }
      resetToIdleState(false);
    }
  }

  @Override public void requestHideSelf(int flags) {
    if (mEnvironment.needDebug()) {
      Log.d(TAG, "DimissSoftInput.");
    }
    dismissCandidateWindow();
    if (null != mSkbContainer && mSkbContainer.isShown()) {
      mSkbContainer.dismissPopups();
    }
    super.requestHideSelf(flags);
  }

  /** Switches the keyboard area to the unified tool page. */
  private void showToolPanel() {
    showToolPanel(-1);
  }

  private void showToolPanel(int tab) {
    if (null == mSkbContainer || null == mInputRoot) return;
    final String savedComposing = (null != mDecInfo && mDecInfo.length() > 0)
        ? mDecInfo.getComposingStr() : null;
    final ImeState savedImeState = mImeState;
    resetToIdleState(false);
    if (null == mToolPanel) {
      mToolPanel = new ToolPanel(this);
      mInputRoot.addView(mToolPanel.getView(), new FrameLayout.LayoutParams(
          LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
      applyBottomInsetPadding(mToolPanel.getView());
    }
    if (null != mSkbContainer) mSkbContainer.dismissPopups();

    // The page replaces the keyboard in place, keeping the same footprint so
    // the app above does not resize when the user switches between them.
    int pageHeight = 0;
    if (null != mInputView) {
      pageHeight = mInputView.getHeight();
      if (pageHeight <= 0) pageHeight = mInputView.getMeasuredHeight();
    }
    if (pageHeight <= 0) {
      pageHeight = mEnvironment.getHeightForCandidates() + mEnvironment.getSkbHeight();
    }

    View toolView = mToolPanel.getView();
    ViewGroup.LayoutParams lp = toolView.getLayoutParams();
    if (lp instanceof FrameLayout.LayoutParams) {
      lp.height = pageHeight;
    } else {
      lp = new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, pageHeight);
    }
    toolView.setLayoutParams(lp);

    if (tab >= 0) {
      mToolPanel.show(tab);
    } else {
      mToolPanel.show();
    }
    if (null != mInputView) mInputView.setVisibility(View.GONE);
    mInputRoot.requestLayout();
    mSavedComposingBeforeTool = savedComposing;
    mSavedImeStateBeforeTool = savedImeState;
  }

  /** Closes the tool page and restores the keyboard in the same footprint. */
  public void dismissToolPanel() {
    if (null != mToolPanel) mToolPanel.hide();
    if (null != mInputView && View.VISIBLE != mInputView.getVisibility()) {
      mInputView.setVisibility(View.VISIBLE);
      if (null != mInputRoot) mInputRoot.requestLayout();
      updateCandidatesVisibility();
      if (null != mCandidatesContainer && ImeState.STATE_IDLE == mImeState
          && mDecInfo.length() == 0) {
        if (mSavedComposingBeforeTool != null && mSavedComposingBeforeTool.length() > 0
            && null != mDecInfo.mIPinyinDecoderService) {
          // Restore the composing session interrupted by the tool panel so the
          // user can continue choosing candidates without retyping.
          try {
            mDecInfo.reset();
            mDecInfo.addSplChar('a', true);
            mDecInfo.mSurface.delete(0, mDecInfo.mSurface.length());
            mDecInfo.mCursorPos = 0;
            for (int i = 0; i < mSavedComposingBeforeTool.length(); i++) {
              mDecInfo.addSplChar(mSavedComposingBeforeTool.charAt(i), false);
            }
            mDecInfo.chooseDecodingCandidate(-1);
            mImeState = mSavedImeStateBeforeTool == null
                ? ImeState.STATE_INPUT : mSavedImeStateBeforeTool;
            showCandidateWindow(true);
          } catch (RuntimeException e) {
            Log.w(TAG, "Unable to restore composing after tool panel", e);
            mCandidatesContainer.showQuickBar();
          }
        } else {
          mCandidatesContainer.showQuickBar();
        }
      }
    }
    mSavedComposingBeforeTool = null;
    mSavedImeStateBeforeTool = null;
  }

  /** Commits text picked from the tool panel. */
  public void commitToolText(String text) {
    if (null == text) return;
    mLastCleared = null;
    resetToIdleState(false);
    InputConnection ic = getCurrentInputConnection();
    if (null != ic) ic.commitText(text, 1);
    syncEnglishSentenceCase();
  }

  /** Opens the phrase editor used by the 常用语 tab. */
  public void launchPhraseEditor(int index) {
    Intent intent = new Intent(this, PhraseEditActivity.class);
    intent.putExtra(PhraseEditActivity.EXTRA_INDEX, index);
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    startActivity(intent);
  }

  /** Attaches a dialog to the IME window without stealing input focus. */
  public void attachImeDialog(Window window) {
    if (null == window || null == mSkbContainer) return;
    WindowManager.LayoutParams lp = window.getAttributes();
    lp.token = mSkbContainer.getWindowToken();
    lp.type = WindowManager.LayoutParams.TYPE_APPLICATION_ATTACHED_DIALOG;
    window.setAttributes(lp);
    window.addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
  }

  /** True when the cursor may be moved by sliding on the space key. */
  public boolean canSlideCursor() {
    return ImeState.STATE_IDLE == mImeState;
  }

  // ------------------------------------------------------------ text editing

  /** Selects all text in the current editor (edit tab). */
  public boolean selectAllText() {
    InputConnection ic = getCurrentInputConnection();
    if (null == ic) return false;
    mLastCleared = null;
    if (ic.performContextMenuAction(android.R.id.selectAll)) {
      showHintBanner(R.string.tool_edit_done);
      return true;
    }
    CharSequence before = ic.getTextBeforeCursor(100000, 0);
    CharSequence after = ic.getTextAfterCursor(100000, 0);
    int beforeLen = null == before ? 0 : before.length();
    int afterLen = null == after ? 0 : after.length();
    boolean ok = ic.setSelection(0, beforeLen + afterLen);
    if (ok) showHintBanner(R.string.tool_edit_done);
    return ok;
  }

  /** Copies the current selection to the system clipboard. */
  public boolean copySelectedText() {
    InputConnection ic = getCurrentInputConnection();
    if (null == ic) return false;
    CharSequence selected = ic.getSelectedText(0);
    if (null == selected || selected.length() == 0) {
      showHintBanner(R.string.tool_edit_no_selection);
      return false;
    }
    if (ic.performContextMenuAction(android.R.id.copy)) {
      showHintBanner(R.string.tool_edit_done);
      return true;
    }
    ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
    if (null == cm) return false;
    cm.setPrimaryClip(ClipData.newPlainText("IMELite", selected));
    showHintBanner(R.string.tool_edit_done);
    return true;
  }

  /** Cuts the current selection to the system clipboard. */
  public boolean cutSelectedText() {
    InputConnection ic = getCurrentInputConnection();
    if (null == ic) return false;
    CharSequence selected = ic.getSelectedText(0);
    if (null == selected || selected.length() == 0) {
      showHintBanner(R.string.tool_edit_no_selection);
      return false;
    }
    mLastCleared = null;
    if (ic.performContextMenuAction(android.R.id.cut)) {
      showHintBanner(R.string.tool_edit_done);
      return true;
    }
    ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
    if (null == cm) return false;
    cm.setPrimaryClip(ClipData.newPlainText("IMELite", selected));
    ic.commitText("", 1);
    showHintBanner(R.string.tool_edit_done);
    return true;
  }

  /** Pastes the system clipboard into the current editor. */
  public boolean pasteClipboard() {
    InputConnection ic = getCurrentInputConnection();
    if (null == ic) return false;
    mLastCleared = null;
    ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
    ClipData clip = null == cm ? null : cm.getPrimaryClip();
    if (null == clip || clip.getItemCount() <= 0 || null == clip.getItemAt(0)) {
      showHintBanner(R.string.tool_edit_nothing_to_paste);
      return false;
    }
    CharSequence text = clip.getItemAt(0).coerceToText(this);
    if (null == text || text.length() == 0) {
      showHintBanner(R.string.tool_edit_nothing_to_paste);
      return false;
    }
    if (ic.performContextMenuAction(android.R.id.paste)) {
      showHintBanner(R.string.tool_edit_done);
      return true;
    }
    ic.commitText(text, 1);
    showHintBanner(R.string.tool_edit_done);
    return true;
  }

  /** Deletes the previous word (or one CJK character) from the editor. */
  public boolean deletePreviousWord() {
    if (null != mInputModeSwitcher && mInputModeSwitcher.isPasswordField()) {
      return false;
    }
    InputConnection ic = getCurrentInputConnection();
    if (null == ic) return false;
    mLastCleared = null;
    resetToIdleState(false);
    CharSequence beforeCs = ic.getTextBeforeCursor(256, 0);
    if (null == beforeCs || beforeCs.length() == 0) {
      showHintBanner(R.string.tool_edit_nothing_to_delete);
      return false;
    }
    String text = beforeCs.toString();
    int end = text.length();
    int start = end;
    while (start > 0 && Character.isWhitespace(text.charAt(start - 1))) start--;
    if (start > 0) {
      int lastCp = text.codePointBefore(start);
      if (isCjkCodePoint(lastCp)) {
        start -= Character.charCount(lastCp);
      } else {
        while (start > 0) {
          int cp = text.codePointBefore(start);
          if (Character.isWhitespace(cp)) break;
          start -= Character.charCount(cp);
        }
      }
    }
    int count = end - start;
    if (count <= 0) {
      showHintBanner(R.string.tool_edit_nothing_to_delete);
      return false;
    }
    ic.deleteSurroundingText(count, 0);
    showHintBanner(R.string.hint_delete_word);
    return true;
  }

  /** Swipe-left on the delete key: deletes the previous word while idle. */
  public boolean handleDeleteWordGesture() {
    if (ImeState.STATE_IDLE != mImeState) return false;
    return deletePreviousWord();
  }

  private static boolean isCjkCodePoint(int cp) {
    return (cp >= 0x3400 && cp <= 0x4DBF)
        || (cp >= 0x4E00 && cp <= 0x9FFF)
        || (cp >= 0xF900 && cp <= 0xFAFF)
        || (cp >= 0x3040 && cp <= 0x30FF)
        || (cp >= 0xAC00 && cp <= 0xD7AF)
        || (cp >= 0x20000 && cp <= 0x2FA1F);
  }

  /** Moves the cursor left (-1) or right (+1) in the current editor. */
  public boolean moveCursorBy(int direction) {
    if (direction == 0 || !canSlideCursor()) return false;
    InputConnection ic = getCurrentInputConnection();
    if (null == ic) return false;
    mLastCleared = null;
    int keyCode = direction > 0 ? KeyEvent.KEYCODE_DPAD_RIGHT : KeyEvent.KEYCODE_DPAD_LEFT;
    ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, keyCode));
    ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, keyCode));
    return true;
  }

  /**
   * Swipe up on the delete key: clears the whole editor and remembers it so a
   * swipe down can restore it.
   */
  public boolean handleDeleteGestureUp() {
    InputConnection ic = getCurrentInputConnection();
    if (null == ic) return false;
    // Never snapshot or expose the contents of password-like fields.
    if (mInputModeSwitcher.isPasswordField()) return false;
    resetToIdleState(false);
    CharSequence beforeCs = ic.getTextBeforeCursor(100000, 0);
    CharSequence afterCs = ic.getTextAfterCursor(100000, 0);
    String before = null == beforeCs ? "" : beforeCs.toString();
    String after = null == afterCs ? "" : afterCs.toString();
    if (before.length() == 0 && after.length() == 0) {
      showHintBanner(R.string.hint_text_empty);
      return false;
    }
    ic.deleteSurroundingText(before.length(), after.length());
    mLastCleared = new DeleteUndoState(before, after);
    mLastClearedTime = SystemClock.uptimeMillis();
    showHintBanner(R.string.hint_text_cleared);
    return true;
  }

  /** Swipe down on the delete key: restores the last cleared text. */
  public boolean handleDeleteGestureDown() {
    if (mInputModeSwitcher.isPasswordField()) return false;
    if (null == mLastCleared) {
      showHintBanner(R.string.hint_undo_none);
      return false;
    }
    InputConnection ic = getCurrentInputConnection();
    if (null == ic) return false;
    resetToIdleState(false);
    DeleteUndoState state = mLastCleared;
    mLastCleared = null;
    String restored = state.before + state.after;
    if (restored.length() > 0) ic.commitText(restored, 1);
    int steps = countCursorSteps(state.after);
    for (int i = 0; i < steps; i++) {
      ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT));
      ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_LEFT));
    }
    showHintBanner(R.string.hint_undo_done);
    return true;
  }

  /**
   * Counts cursor stops in text as an editor moves with DPAD_LEFT. Surrogate
   * pairs count as one character, not two UTF-16 code units.
   */
  private static int countCursorSteps(String text) {
    if (null == text || text.length() == 0) return 0;
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
      try {
        android.icu.text.BreakIterator it =
            android.icu.text.BreakIterator.getCharacterInstance();
        it.setText(text);
        int count = 0;
        while (it.next() != android.icu.text.BreakIterator.DONE) count++;
        return count;
      } catch (Throwable ignored) {
        // Fall back to code point counting below.
      }
    }
    return text.codePointCount(0, text.length());
  }

  /** Shows a short transient hint inside the keyboard area. */
  private void showHintBanner(int textRes) {
    showHintBanner(getString(textRes));
  }

  private void showHintBanner(CharSequence text) {
    if (null == mHintBanner) return;
    mHintBanner.setText(text);
    mHintBanner.setVisibility(View.VISIBLE);
    mHintBanner.bringToFront();
    mHintBanner.removeCallbacks(mHideHintRunnable);
    mHintBanner.postDelayed(mHideHintRunnable, HINT_BANNER_DURATION);
  }

  private void hideHintBanner() {
    if (null == mHintBanner) return;
    mHintBanner.removeCallbacks(mHideHintRunnable);
    if (mHintBanner.getVisibility() != View.GONE) {
      mHintBanner.setVisibility(View.GONE);
    }
  }

  /**
   * Apps targeting API 35+ draw edge-to-edge, including the IME window, so
   * the navigation bar inset must be added below the keyboard and tool page.
   */
  private void applyBottomInsetPadding(final View view) {
    if (null == view || Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) return;
    final int baseBottom = view.getPaddingBottom();
    view.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
      @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
        int bottom;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
          bottom = insets.getInsets(WindowInsets.Type.navigationBars()).bottom;
        } else {
          bottom = insets.getSystemWindowInsetBottom();
        }
        int target = baseBottom + bottom;
        if (v.getPaddingBottom() != target) {
          v.setPadding(v.getPaddingLeft(), v.getPaddingTop(), v.getPaddingRight(), target);
        }
        return insets;
      }
    });
    view.requestApplyInsets();
  }

  private int dp(int value) {
    return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
        getResources().getDisplayMetrics());
  }

  public void showOptionsMenu() {
    AlertDialog.Builder builder = new AlertDialog.Builder(this);
    builder.setCancelable(true);
    builder.setIcon(R.drawable.app_icon);
    builder.setNegativeButton(android.R.string.cancel, null);
    CharSequence itemSettings = getString(R.string.ime_settings_activity_name);
    CharSequence itemInputMethod = getString(R.string.inputMethod);
    builder.setItems(new CharSequence[] { itemSettings,
            getString(R.string.tool_menu_open_settings), itemInputMethod },
        new DialogInterface.OnClickListener() {

          public void onClick(DialogInterface di, int position) {
            di.dismiss();
            switch (position) {
              case 0:
                launchSettings();
                break;
              case 1:
                showToolPanel(ToolPanel.TAB_CLIPBOARD);
                break;
              case 2:
                //                            InputMethodManager.peekInstance()
                //                                    .showInputMethodPicker();
                break;
            }
          }
        });
    builder.setTitle(getString(R.string.ime_name));
    mOptionsDialog = builder.create();
    Window window = mOptionsDialog.getWindow();
    WindowManager.LayoutParams lp = window.getAttributes();
    lp.token = mSkbContainer.getWindowToken();
    lp.type = WindowManager.LayoutParams.TYPE_APPLICATION_ATTACHED_DIALOG;
    window.setAttributes(lp);
    window.addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM);
    mOptionsDialog.show();
  }

  private void launchSettings() {
    Intent intent = new Intent();
    intent.setClass(PinyinIME.this, SettingsActivity.class);
    intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    startActivity(intent);
  }

  private class PopupTimer extends Handler implements Runnable {
    private int mParentLocation[] = new int[2];

    void postShowFloatingWindow() {
      mFloatingContainer.measure(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
      mFloatingWindow.setWidth(mFloatingContainer.getMeasuredWidth());
      mFloatingWindow.setHeight(mFloatingContainer.getMeasuredHeight());
      post(this);
    }

    void cancelShowing() {
      if (mFloatingWindow.isShowing()) {
        mFloatingWindow.dismiss();
      }
      removeCallbacks(this);
    }

    public void run() {
      mCandidatesContainer.getLocationInWindow(mParentLocation);

      if (!mFloatingWindow.isShowing()) {
        mFloatingWindow.showAtLocation(mCandidatesContainer, Gravity.LEFT | Gravity.TOP,
            mParentLocation[0], mParentLocation[1] - mFloatingWindow.getHeight());
      } else {
        mFloatingWindow.update(mParentLocation[0], mParentLocation[1] - mFloatingWindow.getHeight(),
            mFloatingWindow.getWidth(), mFloatingWindow.getHeight());
      }
    }
  }

  /**
   * Used to notify IME that the user selects a candidate or performs an
   * gesture.
   */
  public class ChoiceNotifier extends Handler implements CandidateViewListener {
    PinyinIME mIme;

    ChoiceNotifier(PinyinIME ime) {
      mIme = ime;
    }

    public void onClickChoice(int choiceId) {
      if (choiceId >= 0) {
        mIme.onChoiceTouched(choiceId);
      }
    }

    public void onLongPressChoice(int choiceId) {
      mIme.showCandidateLongPressMenu(choiceId);
    }

    public void onToLeftGesture() {
      if (ImeState.STATE_COMPOSING == mImeState) {
        changeToStateInput(true);
      }
      mCandidatesContainer.pageForward(true, false);
    }

    public void onToRightGesture() {
      if (ImeState.STATE_COMPOSING == mImeState) {
        changeToStateInput(true);
      }
      mCandidatesContainer.pageBackward(true, false);
    }

    public void onToTopGesture() {
    }

    public void onToBottomGesture() {
    }
  }

  public class OnGestureListener extends GestureDetector.SimpleOnGestureListener {
    /**
     * Minimum horizontal travel before a candidate-strip swipe is accepted.
     * Scaled by density in the constructor.
     */
    private static final float MIN_SWIPE_DP = 32f;

    /**
     * Horizontal velocity threshold (px/ms) for a candidate page swipe.
     */
    private static final float MIN_PAGE_SWIPE_VELOCITY = 0.7f;

    /**
     * Vertical-to-horizontal ratio limit. Horizontal travel must be clearly
     * dominant before a swipe is treated as candidate paging.
     */
    private static final float MAX_PAGE_SWIPE_SLOPE = 0.5f;

    /** If it false, detected gestures are ignored. */
    private final boolean mResponseGestures;

    /** The minimum horizontal distance for a page swipe, in pixels. */
    private final int mMinSwipeDistance;

    /** This flag indicates that the current gesture was consumed. */
    private boolean mGestureRecognized;

    public OnGestureListener(boolean responseGestures) {
      mResponseGestures = responseGestures;
      mMinSwipeDistance = Math.max(60,
          Math.round(MIN_SWIPE_DP * getResources().getDisplayMetrics().density));
    }

    @Override public boolean onDown(MotionEvent e) {
      mGestureRecognized = false;
      return false;
    }

    @Override
    public boolean onScroll(MotionEvent e1, MotionEvent e2, float distanceX, float distanceY) {
      if (!mResponseGestures) return false;
      if (mGestureRecognized) return true;
      if (null == e1 || null == e2) return false;

      float dx = e2.getX() - e1.getX();
      float dy = e2.getY() - e1.getY();
      float absDx = Math.abs(dx);
      float absDy = Math.abs(dy);
      if (absDx < mMinSwipeDistance) return false;
      // Only deliberate horizontal swipes page the candidate strip. Vertical
      // drags and diagonal drags must fall through to normal touch handling.
      if (absDy > absDx * MAX_PAGE_SWIPE_SLOPE) return false;

      long span = e2.getEventTime() - e1.getEventTime();
      if (span <= 0) span = 1;
      if (absDx / span < MIN_PAGE_SWIPE_VELOCITY) return false;

      mGestureRecognized = true;
      onDirectionGesture(dx < 0 ? Gravity.LEFT : Gravity.RIGHT);
      return true;
    }

    @Override
    public boolean onFling(MotionEvent me1, MotionEvent me2, float velocityX, float velocityY) {
      return mGestureRecognized;
    }

    public void onDirectionGesture(int gravity) {
      if (Gravity.NO_GRAVITY == gravity) {
        return;
      }

      if (Gravity.LEFT == gravity || Gravity.RIGHT == gravity) {
        if (mCandidatesContainer.isShown()) {
          if (Gravity.LEFT == gravity) {
            mCandidatesContainer.pageForward(true, true);
          } else {
            mCandidatesContainer.pageBackward(true, true);
          }
          return;
        }
      }
    }
  }

  /**
   * Connection used for binding to the Pinyin decoding service.
   */
  public class PinyinDecoderServiceConnection implements ServiceConnection {
    public void onServiceConnected(ComponentName name, IBinder service) {
      mDecInfo.mIPinyinDecoderService = IPinyinDecoderService.Stub.asInterface(service);
    }

    public void onServiceDisconnected(ComponentName name) {
      // The decoder process died. Drop the dead binder and try to recover,
      // otherwise every later call would fail silently and the IME would
      // look permanently broken.
      Log.w(TAG, "Pinyin decoder service disconnected; rebinding");
      mDecInfo.mIPinyinDecoderService = null;
      mDecoderServiceBound = false;
      startPinyinDecoderService();
    }
  }

  public enum ImeState {
    STATE_BYPASS, STATE_IDLE, STATE_INPUT, STATE_COMPOSING, STATE_PREDICT, STATE_APP_COMPLETION
  }

  public class DecodingInfo {
    /**
     * Maximum length of the Pinyin string
     */
    private static final int PY_STRING_MAX = 28;

    /**
     * Maximum number of candidates to display in one page.
     */
    private static final int MAX_PAGE_SIZE_DISPLAY = 10;

    /**
     * Spelling (Pinyin) string.
     */
    private StringBuffer mSurface;

    /**
     * Byte buffer used as the Pinyin string parameter for native function
     * call.
     */
    private byte mPyBuf[];

    /**
     * The length of surface string successfully decoded by engine.
     */
    private int mSurfaceDecodedLen;

    /**
     * Composing string.
     */
    private String mComposingStr;

    /**
     * Length of the active composing string.
     */
    private int mActiveCmpsLen;

    /**
     * Composing string for display, it is copied from mComposingStr, and
     * add spaces between spellings.
     **/
    private String mComposingStrDisplay;

    /**
     * Length of the active composing string for display.
     */
    private int mActiveCmpsDisplayLen;

    /**
     * The first full sentence choice.
     */
    private String mFullSent;

    /**
     * Number of characters which have been fixed.
     */
    private int mFixedLen;

    /**
     * If this flag is true, selection is finished.
     */
    private boolean mFinishSelection;

    /**
     * The starting position for each spelling. The first one is the number
     * of the real starting position elements.
     */
    private int mSplStart[];

    /**
     * Editing cursor in mSurface.
     */
    private int mCursorPos;

    /**
     * Remote Pinyin-to-Hanzi decoding engine service.
     */
    private IPinyinDecoderService mIPinyinDecoderService;

    /**
     * The complication information suggested by application.
     */
    private CompletionInfo[] mAppCompletions;

    /**
     * The total number of choices for display. The list may only contains
     * the first part. If user tries to navigate to next page which is not
     * in the result list, we need to get these items.
     * 当前显示的候选项个数
     **/
    public int mTotalChoicesNum;

    /**
     * Candidate list. The first one is the full-sentence candidate.
     */
    public List<String> mCandidatesList = new Vector<String>();

    /**
     * Element i stores the starting position of page i.
     */
    public Vector<Integer> mPageStart = new Vector<Integer>();

    /**
     * Element i stores the number of characters to page i.
     */
    public Vector<Integer> mCnToPage = new Vector<Integer>();

    /**
     * The position to delete in Pinyin string. If it is less than 0, IME
     * will do an incremental search, otherwise IME will do a deletion
     * operation. if {@link #mIsPosInSpl} is true, IME will delete the whole
     * string for mPosDelSpl-th spelling, otherwise it will only delete
     * mPosDelSpl-th character in the Pinyin string.
     */
    public int mPosDelSpl = -1;

    /**
     * If {@link #mPosDelSpl} is big than or equal to 0, this member is used
     * to indicate that whether the position is counted in spelling id or
     * character.
     */
    public boolean mIsPosInSpl;

    public DecodingInfo() {
      mSurface = new StringBuffer();
      mSurfaceDecodedLen = 0;
    }

    public void reset() {
      mSurface.delete(0, mSurface.length());
      mSurfaceDecodedLen = 0;
      mCursorPos = 0;
      mFullSent = "";
      mFixedLen = 0;
      mFinishSelection = false;
      mComposingStr = "";
      mComposingStrDisplay = "";
      mActiveCmpsLen = 0;
      mActiveCmpsDisplayLen = 0;

      resetCandidates();
    }

    public boolean isCandidatesListEmpty() {
      return mCandidatesList.size() == 0;
    }

    public boolean isSplStrFull() {
      if (mSurface.length() >= PY_STRING_MAX - 1) return true;
      return false;
    }

    /**
     * 将字符串添加到拼音串中
     *
     * @param ch 待添加的字符
     * @param reset 是否重置当前拼音串
     */
    public void addSplChar(char ch, boolean reset) {
      if (reset) {
        mSurface.delete(0, mSurface.length());
        mSurfaceDecodedLen = 0;
        mCursorPos = 0;
        try {
          mIPinyinDecoderService.imResetSearch();
        } catch (RemoteException e) {
        }
      }
      mSurface.insert(mCursorPos, ch);
      mCursorPos++;
    }

    /**
     * Prepare to delete before cursor. We may delete a spelling char if
     * the cursor is in the range of unfixed part, delete a whole spelling
     * if the cursor in inside the range of the fixed part.
     * This function only marks the position used to delete.
     */
    public void prepareDeleteBeforeCursor() {
      if (mCursorPos > 0) {
        int pos;
        for (pos = 0; pos < mFixedLen; pos++) {
          if (mSplStart[pos + 2] >= mCursorPos && mSplStart[pos + 1] < mCursorPos) {
            mPosDelSpl = pos;
            mCursorPos = mSplStart[pos + 1];
            mIsPosInSpl = true;
            break;
          }
        }
        if (mPosDelSpl < 0) {
          mPosDelSpl = mCursorPos - 1;
          mCursorPos--;
          mIsPosInSpl = false;
        }
      }
    }

    /**
     * @return 拼音串的长度
     */
    public int length() {
      return mSurface.length();
    }

    public char charAt(int index) {
      return mSurface.charAt(index);
    }

    public StringBuffer getOriginalSplStr() {
      return mSurface;
    }

    public int getSplStrDecodedLen() {
      return mSurfaceDecodedLen;
    }

    public int[] getSplStart() {
      return mSplStart;
    }

    public String getComposingStr() {
      return mComposingStr;
    }

    public String getComposingStrActivePart() {
      if (mActiveCmpsLen > mComposingStr.length()) return mComposingStr;
      return mComposingStr.substring(0, mActiveCmpsLen);
    }

    public int getActiveCmpsLen() {
      return mActiveCmpsLen;
    }

    public String getComposingStrForDisplay() {
      return mComposingStrDisplay;
    }

    public int getActiveCmpsDisplayLen() {
      return mActiveCmpsDisplayLen;
    }

    public String getFullSent() {
      return mFullSent;
    }

    public String getCurrentFullSent(int activeCandPos) {
      try {
        String retStr = mFullSent.substring(0, mFixedLen);
        retStr += mCandidatesList.get(activeCandPos);
        return retStr;
      } catch (Exception e) {
        return "";
      }
    }

    public void resetCandidates() {
      mCandidatesList.clear();
      mTotalChoicesNum = 0;

      mPageStart.clear();
      mPageStart.add(0);
      mCnToPage.clear();
      mCnToPage.add(0);
    }

    public boolean candidatesFromApp() {
      return ImeState.STATE_APP_COMPLETION == mImeState;
    }

    public boolean canDoPrediction() {
      return mComposingStr.length() == mFixedLen;
    }

    public boolean selectionFinished() {
      return mFinishSelection;
    }

    /**
     * After the user chooses a candidate, input method will do a
     * re-decoding and give the new candidate list.
     * If candidate id is less than 0, means user is inputting Pinyin,
     * not selecting any choice.
     *
     * @param candId 候选项 id, id < 0 表示用户正在输入拼音
     */
    private void chooseDecodingCandidate(int candId) {
      if (mImeState != ImeState.STATE_PREDICT) {
        resetCandidates();
        int totalChoicesNum = 0;
        try {
          if (candId < 0) { // 正在输入拼音
            if (length() == 0) {
              totalChoicesNum = 0;
            } else {
              if (mPyBuf == null) mPyBuf = new byte[PY_STRING_MAX];
              for (int i = 0; i < length(); i++)
                mPyBuf[i] = (byte) charAt(i);
              mPyBuf[length()] = 0;

              if (mPosDelSpl < 0) {
                totalChoicesNum = mIPinyinDecoderService.imSearch(mPyBuf, length());
              } else {
                boolean clear_fixed_this_step = true;
                if (ImeState.STATE_COMPOSING == mImeState) {
                  clear_fixed_this_step = false;
                }
                totalChoicesNum = mIPinyinDecoderService.imDelSearch(mPosDelSpl, mIsPosInSpl,
                    clear_fixed_this_step);
                mPosDelSpl = -1;
              }
            }
          } else {
            totalChoicesNum = mIPinyinDecoderService.imChoose(candId);
          }
        } catch (RemoteException e) {
        }
        updateDecInfoForSearch(totalChoicesNum);
      }
    }

    private void updateDecInfoForSearch(int totalChoicesNum) {
      mTotalChoicesNum = totalChoicesNum;
      if (mTotalChoicesNum < 0) {
        mTotalChoicesNum = 0;
        return;
      }

      try {
        String pyStr;

        mSplStart = mIPinyinDecoderService.imGetSplStart();
        pyStr = mIPinyinDecoderService.imGetPyStr(false);
        mSurfaceDecodedLen = mIPinyinDecoderService.imGetPyStrLen(true);
        if (mSurfaceDecodedLen > pyStr.length()) mSurfaceDecodedLen = pyStr.length();

        mFullSent = mIPinyinDecoderService.imGetChoice(0);
        mFixedLen = mIPinyinDecoderService.imGetFixedLen();

        // Update the surface string to the one kept by engine.
        mSurface.replace(0, mSurface.length(), pyStr);

        if (mCursorPos > mSurface.length()) mCursorPos = mSurface.length();
        mComposingStr =
            mFullSent.substring(0, mFixedLen) + mSurface.substring(mSplStart[mFixedLen + 1]);

        mActiveCmpsLen = mComposingStr.length();
        if (mSurfaceDecodedLen > 0) {
          mActiveCmpsLen = mActiveCmpsLen - (mSurface.length() - mSurfaceDecodedLen);
        }

        // Prepare the display string.
        if (0 == mSurfaceDecodedLen) {
          mComposingStrDisplay = mComposingStr;
          mActiveCmpsDisplayLen = mComposingStr.length();
        } else {
          mComposingStrDisplay = mFullSent.substring(0, mFixedLen);
          for (int pos = mFixedLen + 1; pos < mSplStart.length - 1; pos++) {
            mComposingStrDisplay += mSurface.substring(mSplStart[pos], mSplStart[pos + 1]);
            if (mSplStart[pos + 1] < mSurfaceDecodedLen) {
              mComposingStrDisplay += " ";
            }
          }
          mActiveCmpsDisplayLen = mComposingStrDisplay.length();
          if (mSurfaceDecodedLen < mSurface.length()) {
            mComposingStrDisplay += mSurface.substring(mSurfaceDecodedLen);
          }
        }

        if (mSplStart.length == mFixedLen + 2) {
          mFinishSelection = true;
        } else {
          mFinishSelection = false;
        }
      } catch (RemoteException e) {
        Log.w(TAG, "PinyinDecoderService died", e);
      } catch (Exception e) {
        mTotalChoicesNum = 0;
        mComposingStr = "";
      }
      // Prepare page 0.
      if (!mFinishSelection) {
        preparePage(0);
      }
    }

    private void choosePredictChoice(int choiceId) {
      if (ImeState.STATE_PREDICT != mImeState || choiceId < 0 || choiceId >= mTotalChoicesNum) {
        return;
      }

      String tmp = mCandidatesList.get(choiceId);

      resetCandidates();

      mCandidatesList.add(tmp);
      mTotalChoicesNum = 1;

      mSurface.replace(0, mSurface.length(), "");
      mCursorPos = 0;
      mFullSent = tmp;
      mFixedLen = tmp.length();
      mComposingStr = mFullSent;
      mActiveCmpsLen = mFixedLen;

      mFinishSelection = true;
    }

    public String getCandidate(int candId) {
      // Only loaded items can be gotten, so we use mCandidatesList.size()
      // instead mTotalChoiceNum.
      if (candId < 0 || candId >= mCandidatesList.size()) {
        return null;
      }
      return mCandidatesList.get(candId);
    }

    private void getCandiagtesForCache() {
      int fetchStart = mCandidatesList.size();
      int fetchSize = mTotalChoicesNum - fetchStart;
      if (fetchSize > MAX_PAGE_SIZE_DISPLAY) {
        fetchSize = MAX_PAGE_SIZE_DISPLAY;
      }
      try {
        List<String> newList = null;
        if (ImeState.STATE_INPUT == mImeState
            || ImeState.STATE_IDLE == mImeState
            || ImeState.STATE_COMPOSING == mImeState) {
          newList = mIPinyinDecoderService.imGetChoiceList(fetchStart, fetchSize, mFixedLen);
        } else if (ImeState.STATE_PREDICT == mImeState) {
          newList = mIPinyinDecoderService.imGetPredictList(fetchStart, fetchSize);
        } else if (ImeState.STATE_APP_COMPLETION == mImeState) {
          newList = new ArrayList<String>();
          if (null != mAppCompletions) {
            int fetchEnd = Math.min(fetchStart + fetchSize, mAppCompletions.length);
            for (int pos = fetchStart; pos < fetchEnd; pos++) {
              CompletionInfo ci = mAppCompletions[pos];
              if (null != ci) {
                CharSequence s = ci.getText();
                if (null != s) newList.add(s.toString());
              }
            }
          }
        }
        if (null != newList) mCandidatesList.addAll(newList);
      } catch (RemoteException e) {
        Log.w(TAG, "PinyinDecoderService died", e);
      }
    }

    public boolean pageReady(int pageNo) {
      // If the page number is less than 0, return false
      if (pageNo < 0) return false;

      // Page pageNo's ending information is not ready.
      if (mPageStart.size() <= pageNo + 1) {
        return false;
      }

      return true;
    }

    public boolean preparePage(int pageNo) {
      // If the page number is less than 0, return false
      if (pageNo < 0) return false;

      // Make sure the starting information for page pageNo is ready.
      if (mPageStart.size() <= pageNo) {
        return false;
      }

      // Page pageNo's ending information is also ready.
      if (mPageStart.size() > pageNo + 1) {
        return true;
      }

      // If cached items is enough for page pageNo.
      if (mCandidatesList.size() - mPageStart.elementAt(pageNo) >= MAX_PAGE_SIZE_DISPLAY) {
        return true;
      }

      // Try to get more items from engine
      getCandiagtesForCache();

      // Try to find if there are available new items to display.
      // If no new item, return false;
      if (mPageStart.elementAt(pageNo) >= mCandidatesList.size()) {
        return false;
      }

      // If there are new items, return true;
      return true;
    }

    public void preparePredicts(CharSequence history) {
      if (null == history) return;

      resetCandidates();

      if (Settings.getPrediction()) {
        String preEdit = history.toString();
        int predictNum = 0;
        if (null != preEdit) {
          try {
            mTotalChoicesNum = mIPinyinDecoderService.imGetPredictsNum(preEdit);
          } catch (RemoteException e) {
            return;
          }
        }
      }

      preparePage(0);
      mFinishSelection = false;
    }

    private void prepareAppCompletions(CompletionInfo completions[]) {
      resetCandidates();
      mAppCompletions = completions;
      mTotalChoicesNum = completions.length;
      preparePage(0);
      mFinishSelection = false;
      return;
    }

    public int getCurrentPageSize(int currentPage) {
      if (mPageStart.size() <= currentPage + 1) return 0;
      return mPageStart.elementAt(currentPage + 1) - mPageStart.elementAt(currentPage);
    }

    public int getCurrentPageStart(int currentPage) {
      if (mPageStart.size() < currentPage + 1) return mTotalChoicesNum;
      return mPageStart.elementAt(currentPage);
    }

    public boolean pageForwardable(int currentPage) {
      if (mPageStart.size() <= currentPage + 1) return false;
      if (mPageStart.elementAt(currentPage + 1) >= mTotalChoicesNum) {
        return false;
      }
      return true;
    }

    public boolean pageBackwardable(int currentPage) {
      if (currentPage > 0) return true;
      return false;
    }

    public boolean charBeforeCursorIsSeparator() {
      int len = mSurface.length();
      if (mCursorPos > len) return false;
      if (mCursorPos > 0 && mSurface.charAt(mCursorPos - 1) == '\'') {
        return true;
      }
      return false;
    }

    public int getCursorPos() {
      return mCursorPos;
    }

    public int getCursorPosInCmps() {
      int cursorPos = mCursorPos;
      int fixedLen = 0;

      for (int hzPos = 0; hzPos < mFixedLen; hzPos++) {
        if (mCursorPos >= mSplStart[hzPos + 2]) {
          cursorPos -= mSplStart[hzPos + 2] - mSplStart[hzPos + 1];
          cursorPos += 1;
        }
      }
      return cursorPos;
    }

    public int getCursorPosInCmpsDisplay() {
      int cursorPos = getCursorPosInCmps();
      // +2 is because: one for mSplStart[0], which is used for other
      // purpose(The length of the segmentation string), and another
      // for the first spelling which does not need a space before it.
      for (int pos = mFixedLen + 2; pos < mSplStart.length - 1; pos++) {
        if (mCursorPos <= mSplStart[pos]) {
          break;
        } else {
          cursorPos++;
        }
      }
      return cursorPos;
    }

    public void moveCursorToEdge(boolean left) {
      if (left) {
        mCursorPos = 0;
      } else {
        mCursorPos = mSurface.length();
      }
    }

    // Move cursor. If offset is 0, this function can be used to adjust
    // the cursor into the bounds of the string.
    public void moveCursor(int offset) {
      if (offset > 1 || offset < -1) return;

      if (offset != 0) {
        int hzPos = 0;
        for (hzPos = 0; hzPos <= mFixedLen; hzPos++) {
          if (mCursorPos == mSplStart[hzPos + 1]) {
            if (offset < 0) {
              if (hzPos > 0) {
                offset = mSplStart[hzPos] - mSplStart[hzPos + 1];
              }
            } else {
              if (hzPos < mFixedLen) {
                offset = mSplStart[hzPos + 2] - mSplStart[hzPos + 1];
              }
            }
            break;
          }
        }
      }
      mCursorPos += offset;
      if (mCursorPos < 0) {
        mCursorPos = 0;
      } else if (mCursorPos > mSurface.length()) {
        mCursorPos = mSurface.length();
      }
    }

    public int getSplNum() {
      return mSplStart[0];
    }

    public int getFixedLen() {
      return mFixedLen;
    }
  }
}
