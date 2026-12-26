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

package cn.lovexiaov.lite.ime.ui;

import android.content.Context;
import android.content.res.Resources;
import android.inputmethodservice.InputMethodService;
import android.os.Handler;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.View.OnTouchListener;
import android.widget.PopupWindow;
import android.widget.RelativeLayout;
import android.widget.ViewFlipper;

import cn.lovexiaov.lite.ime.common.Environment;
import cn.lovexiaov.lite.ime.InputModeSwitcher;
import cn.lovexiaov.lite.ime.PinyinIME;
import cn.lovexiaov.lite.ime.R;
import cn.lovexiaov.lite.ime.common.SkbPool;
import cn.lovexiaov.lite.ime.setting.Settings;
import cn.lovexiaov.lite.ime.skb.SoftKey;
import cn.lovexiaov.lite.ime.skb.SoftKeyboard;

/**
 * The top container to host soft keyboard view(s).
 */
public class SkbContainer extends RelativeLayout implements OnTouchListener {
  /**
   * Used to skip move events whose position is still within a few dp of the
   * previous touch event.
   */
  private final int mMoveTolerance;
  /** Slop (px) allowed before a tap on a plain character key follows the finger. */
  private final int mTapKeySlopPx;

  /**
   * If this member is true, PopupWindow is used to show on-key highlight
   * effect.
   */
  private static boolean POPUPWINDOW_FOR_PRESSED_UI = false;

  /**
   * The current soft keyboard layout.
   *
   * @see cn.lovexiaov.lite.ime.InputModeSwitcher for detailed layout
   * definitions.
   */
  private int mSkbLayout = 0;

  /**
   * The input method service.
   */
  private InputMethodService mService;

  /**
   * Input mode switcher used to switch between different modes like Chinese,
   * English, etc.
   */
  private InputModeSwitcher mInputModeSwitcher;

  private Environment mEnvironment;

  private ViewFlipper mSkbFlipper;

  /**
   * The popup balloon hint for key press/release.
   */
  private BalloonHint mBalloonPopup;

  /**
   * The on-key balloon hint for key press/release.
   */
  private BalloonHint mBalloonOnKey = null;

  /** The major sub soft keyboard. */
  private SoftKeyboardView mMajorView;

  /**
   * The last parameter when function {@link #toggleCandidateMode(boolean)}
   * was called.
   */
  private boolean mLastCandidatesShowing;

  /** Used to indicate whether a popup soft keyboard is shown. */
  private boolean mPopupSkbShow = false;

  /** One-handed alignment: off, left or right. */
  private int mOneHandedMode = Settings.ONE_HANDED_OFF;

  /**
   * Used to indicate whether a popup soft keyboard is just shown, and waits
   * for the touch event to release. After the release, the popup window can
   * response to touch events.
   **/
  private boolean mPopupSkbNoResponse = false;

  /** Popup sub keyboard. */
  private PopupWindow mPopupSkb;

  /** The view of the popup sub soft keyboard. */
  private SoftKeyboardView mPopupSkbView;

  private int mPopupX;

  private int mPopupY;

  /**
   * When user presses a key, a timer is started, when it times out, it is
   * necessary to detect whether user still holds the key.
   */
  private volatile boolean mWaitForTouchUp = false;

  /**
   * When user drags on the soft keyboard and the distance is enough, this
   * drag will be recognized as a gesture and a gesture-based action will be
   * taken, in this situation, ignore the consequent events.
   */
  private volatile boolean mDiscardEvent = false;

  /**
   * The x coordination of the last touch event.
   */
  private int mXLast;

  /**
   * The y coordination of the last touch event.
   */
  private int mYLast;

  /**
   * The soft keyboard view.
   */
  private SoftKeyboardView mSkv;

  /**
   * The position of the soft keyboard view in the container.
   */
  private int mSkvPosInContainer[] = new int[2];

  /**
   * The key pressed by user.
   */
  private SoftKey mSoftKeyDown = null;

  /**
   * Used to timeout a press if user holds the key for a long time.
   */
  private LongPressTimer mLongPressTimer;

  /**
   * For temporary use.
   */
  private int mXyPosTmp[] = new int[2];

  private Context mContext;

  // Key gestures: slide on space to move the cursor, slide on delete to
  // clear the editor (up) or restore it (down), swipe up on keys with a
  // secondary label to input it, and swipe up on Shift to lock caps.
  private static final int KEY_GESTURE_NONE = 0;
  private static final int KEY_GESTURE_SPACE = 1;
  private static final int KEY_GESTURE_DELETE = 2;
  private static final int KEY_GESTURE_SWIPE_UP = 3;
  private static final int KEY_GESTURE_SHIFT_CAPS = 4;
  private int mKeyGesture = KEY_GESTURE_NONE;
  private boolean mGestureActive = false;
  private boolean mDeleteSwipeTriggered = false;
  private boolean mSwipeUpTriggered = false;
  /** Key where the current touch started; gestures stay anchored to it. */
  private SoftKey mGestureKey;
  private float mGestureLeft;
  private float mGestureRight;
  private float mGestureTop;
  private float mGestureBottom;
  private float mGestureDownX;
  private float mGestureDownY;
  private float mLastGestureX;
  private float mSlideAccumX;
  private int mSlideStepPx;
  private int mDeleteThresholdPx;
  private int mDeleteWordThresholdPx;
  private int mSwipeUpThresholdPx;
  /** Minimum distance for any deliberate key gesture. */
  private final int mMinGesturePx;
  /** Movement above this is no longer treated as a plain space tap. */
  private final int mTapCancelSlopPx;

  public SkbContainer(Context context, AttributeSet attrs) {
    super(context, attrs);
    mContext = context;

    mEnvironment = Environment.getInstance();

    mLongPressTimer = new LongPressTimer(this);

    float density = context.getResources().getDisplayMetrics().density;
    mMoveTolerance = Math.max(6, Math.round(4f * density));
    mTapKeySlopPx = Math.max(18, Math.round(10f * density));
    mMinGesturePx = Math.max(1, Math.round(20f * density));
    mTapCancelSlopPx = Math.max(mMoveTolerance * 2, Math.round(12f * density));
    mBalloonPopup = new BalloonHint(context, this, MeasureSpec.AT_MOST);
    if (POPUPWINDOW_FOR_PRESSED_UI) {
      mBalloonOnKey = new BalloonHint(context, this, MeasureSpec.AT_MOST);
    }

    mPopupSkb = new PopupWindow(mContext);
    mPopupSkb.setBackgroundDrawable(null);
    mPopupSkb.setClippingEnabled(false);
  }

  public void setService(InputMethodService service) {
    mService = service;
  }

  public void setInputModeSwitcher(InputModeSwitcher inputModeSwitcher) {
    mInputModeSwitcher = inputModeSwitcher;
  }

  public boolean isCurrentSkbSticky() {
    if (null == mMajorView) return true;
    SoftKeyboard skb = mMajorView.getSoftKeyboard();
    if (null != skb) {
      return skb.getStickyFlag();
    }
    return true;
  }

  public void toggleCandidateMode(boolean candidatesShowing) {
    if (null == mMajorView
        || !mInputModeSwitcher.isChineseText()
        || mLastCandidatesShowing == candidatesShowing) {
      return;
    }
    mLastCandidatesShowing = candidatesShowing;

    SoftKeyboard skb = mMajorView.getSoftKeyboard();
    if (null == skb) return;

    int state = mInputModeSwitcher.getTooggleStateForCnCand();
    if (!candidatesShowing) {
      skb.disableToggleState(state, false);
      skb.enableToggleStates(mInputModeSwitcher.getToggleStates());
    } else {
      skb.enableToggleState(state, false);
    }

    mMajorView.invalidate();
  }

  public void updateInputMode() {
    int skbLayout = mInputModeSwitcher.getSkbLayout();
    if (mSkbLayout != skbLayout || null == mMajorView
        || null == mMajorView.getSoftKeyboard()) {
      mSkbLayout = skbLayout;
      updateSkbLayout();
    }

    mLastCandidatesShowing = false;

    if (null == mMajorView) return;

    SoftKeyboard skb = mMajorView.getSoftKeyboard();
    if (null == skb) return;
    skb.enableToggleStates(mInputModeSwitcher.getToggleStates());
    // Toggle states change the drawn rows and key labels in place. The
    // keyboard view keeps its own display list, so it has to be invalidated
    // as well or switching between email/URI rows leaves the old row visible.
    mMajorView.invalidate();
    invalidate();
    return;
  }

  /** Width used by the keyboard; narrowed when one-handed mode is active. */
  private int getKeyboardWidth() {
    int screenWidth = mEnvironment.getScreenWidth();
    if (Settings.ONE_HANDED_OFF == mOneHandedMode) {
      return screenWidth;
    }
    return Math.max(1, (int) (screenWidth * 0.88f));
  }

  /** Changes one-handed alignment and rebuilds key geometry when needed. */
  public void setOneHandedMode(int mode) {
    mOneHandedMode = mode;
  }

  private void updateSkbLayout() {
    int screenWidth = getKeyboardWidth();
    int keyHeight = mEnvironment.getKeyHeight();
    int skbHeight = mEnvironment.getSkbHeight();

    Resources r = mContext.getResources();
    if (null == mSkbFlipper) {
      mSkbFlipper = (ViewFlipper) findViewById(R.id.alpha_floatable);
    }
    mMajorView = (SoftKeyboardView) mSkbFlipper.getChildAt(0);

    SoftKeyboard majorSkb = null;
    SkbPool skbPool = SkbPool.getInstance();

    // All currently supported layouts use the same XML for both the
    // template and the keyboard. Using a direct call also avoids a switch
    // over R.xml IDs, which are not compile-time constants in modern AGP.
    majorSkb = skbPool.getSoftKeyboard(mSkbLayout, mSkbLayout, screenWidth, skbHeight, mContext);

    if (null == majorSkb || !mMajorView.setSoftKeyboard(majorSkb)) {
      return;
    }
    mMajorView.setBalloonHint(mBalloonOnKey, mBalloonPopup, false);
    mMajorView.setVisibility(View.VISIBLE);
    mMajorView.requestLayout();
    mMajorView.invalidate();
    requestLayout();
    invalidate();
  }

  /** Rebuilds the keyboard after a layout-affecting setting changed. */
  public void refreshSkbLayout() {
    if (null == mInputModeSwitcher) return;
    SkbPool.getInstance().resetCachedSkb();
    mSkbLayout = 0;
    updateInputMode();
    requestLayout();
    invalidate();
  }

  /** Resets any in-progress key gesture and stops long-press timers. */
  public void cancelKeyGesture() {
    mKeyGesture = KEY_GESTURE_NONE;
    mGestureKey = null;
    mGestureActive = false;
    mDeleteSwipeTriggered = false;
    mSwipeUpTriggered = false;
    mSlideAccumX = 0;
    mWaitForTouchUp = false;
    resetKeyPress(0);
  }

  private void configureKeyGesture() {
    mKeyGesture = KEY_GESTURE_NONE;
    mSwipeUpTriggered = false;
    mDeleteSwipeTriggered = false;
    if (null == mGestureKey || mPopupSkbShow) return;
    int keyCode = mGestureKey.getKeyCode();
    boolean keyCodeKey = mGestureKey.isKeyCodeKey();
    if (keyCodeKey && KeyEvent.KEYCODE_SPACE == keyCode) {
      if ((mService instanceof PinyinIME)
          && ((PinyinIME) mService).canSlideCursor()) {
        mKeyGesture = KEY_GESTURE_SPACE;
        mSlideStepPx = Math.max(mMinGesturePx,
            Math.round(mGestureKey.width() * 0.42f));
      }
    } else if (keyCodeKey && KeyEvent.KEYCODE_DEL == keyCode) {
      mKeyGesture = KEY_GESTURE_DELETE;
      mDeleteThresholdPx = Math.max(mMinGesturePx,
          Math.round(mGestureKey.height() * 0.75f));
      mDeleteWordThresholdPx = Math.max(mMinGesturePx,
          Math.round(mGestureKey.width() * 0.65f));
    } else if (null != mGestureKey.getSwipeUpLabel()
        && mGestureKey.getSwipeUpLabel().length() > 0) {
      mKeyGesture = KEY_GESTURE_SWIPE_UP;
      mSwipeUpThresholdPx = Math.max(mMinGesturePx,
          Math.round(mGestureKey.height() * 0.55f));
    } else if (mGestureKey.isUserDefKey()
        && InputModeSwitcher.USERDEF_KEYCODE_SHIFT_1 == keyCode) {
      mKeyGesture = KEY_GESTURE_SHIFT_CAPS;
      mSwipeUpThresholdPx = Math.max(mMinGesturePx,
          Math.round(mGestureKey.height() * 0.55f));
    }
  }

  private boolean isNearAnchorHorizontal(int x, float marginFraction) {
    if (null == mGestureKey) return false;
    float margin = mGestureKey.width() * marginFraction;
    return x >= mGestureLeft - margin && x <= mGestureRight + margin;
  }

  private boolean isNearAnchorVertical(int y, float marginFraction) {
    if (null == mGestureKey) return false;
    float margin = mGestureKey.height() * marginFraction;
    return y >= mGestureTop - margin && y <= mGestureBottom + margin;
  }

  private void beginKeyGesture(int x, int y, SoftKey anchorKey) {
    mKeyGesture = KEY_GESTURE_NONE;
    mGestureActive = false;
    mDeleteSwipeTriggered = false;
    mSwipeUpTriggered = false;
    mSlideAccumX = 0;
    mGestureDownX = x;
    mGestureDownY = y;
    mLastGestureX = x;
    mGestureKey = anchorKey;
    if (null != anchorKey) {
      mGestureLeft = anchorKey.mLeft + mSkvPosInContainer[0];
      mGestureRight = anchorKey.mRight + mSkvPosInContainer[0];
      mGestureTop = anchorKey.mTop + mSkvPosInContainer[1];
      mGestureBottom = anchorKey.mBottom + mSkvPosInContainer[1];
    }
    configureKeyGesture();
  }

  private boolean handleKeyGestureMove(int x, int y) {
    if (KEY_GESTURE_NONE == mKeyGesture || !(mService instanceof PinyinIME)) {
      return false;
    }
    PinyinIME ime = (PinyinIME) mService;
    float dx = x - mGestureDownX;
    float dy = y - mGestureDownY;
    float absDx = Math.abs(dx);
    float absDy = Math.abs(dy);
    if (KEY_GESTURE_SWIPE_UP == mKeyGesture || KEY_GESTURE_SHIFT_CAPS == mKeyGesture) {
      // Swipe-up must be clearly vertical and stay near the key that was
      // originally pressed, so a diagonal drag or crossing into another key
      // does not trigger a different key's secondary label.
      if (!mSwipeUpTriggered
          && -dy >= mSwipeUpThresholdPx
          && -dy > absDx * 1.5f
          && isNearAnchorHorizontal(x, 0.25f)) {
        mSwipeUpTriggered = true;
        mGestureActive = true;
        mDiscardEvent = true;
        mWaitForTouchUp = false;
        mLongPressTimer.removeTimer();
        if (null != mSkv) mSkv.resetKeyPress(0);
        if (KEY_GESTURE_SWIPE_UP == mKeyGesture) {
          String swipeLabel = null == mGestureKey ? null : mGestureKey.getSwipeUpLabel();
          if (null != swipeLabel && swipeLabel.length() > 0) {
            ime.responseSwipeUpText(swipeLabel);
          }
        } else {
          ime.toggleShiftCapsFromGesture();
        }
      }
      return mSwipeUpTriggered;
    }
    if (KEY_GESTURE_SPACE == mKeyGesture) {
      if (!mGestureActive) {
        if (mDiscardEvent) return true;
        boolean horizontalSlide = absDx > absDy * 1.5f
            && isNearAnchorVertical(y, 0.35f);
        if (!horizontalSlide) {
          // Absorb non-horizontal movement on the space bar. Slight drift
          // still enters a space; a real drag is cancelled instead of typing
          // whichever neighboring key happens to be under the finger.
          if (Math.max(absDx, absDy) > mTapCancelSlopPx) {
            mDiscardEvent = true;
            mWaitForTouchUp = false;
            mLongPressTimer.removeTimer();
            if (null != mSkv) mSkv.resetKeyPress(0);
          }
          return true;
        }
        if (absDx < mSlideStepPx) {
          // Horizontal movement below the cursor-step threshold is still a
          // space press; keep absorbing it so it cannot select a neighbor.
          return true;
        }
        // Space-cursor sliding needs deliberate horizontal movement; a
        // slightly slanted space tap must still enter a space.
        mGestureActive = true;
        mDiscardEvent = true;
        mWaitForTouchUp = false;
        mLongPressTimer.removeTimer();
        mSlideAccumX = dx;
      } else {
        mSlideAccumX += x - mLastGestureX;
      }
      mLastGestureX = x;
      while (mSlideAccumX >= mSlideStepPx) {
        if (!ime.moveCursorBy(1)) {
          mSlideAccumX = 0;
          break;
        }
        mSlideAccumX -= mSlideStepPx;
      }
      while (mSlideAccumX <= -mSlideStepPx) {
        if (!ime.moveCursorBy(-1)) {
          mSlideAccumX = 0;
          break;
        }
        mSlideAccumX += mSlideStepPx;
      }
      return true;
    }
    if (KEY_GESTURE_DELETE == mKeyGesture) {
      if (!mDeleteSwipeTriggered) {
        if (-dy >= mDeleteThresholdPx
            && -dy > absDx * 1.5f
            && isNearAnchorHorizontal(x, 0.25f)) {
          mDeleteSwipeTriggered = true;
          mGestureActive = true;
          mDiscardEvent = true;
          mWaitForTouchUp = false;
          mLongPressTimer.removeTimer();
          if (null != mSkv) mSkv.resetKeyPress(0);
          ime.handleDeleteGestureUp();
        } else if (dy >= mDeleteThresholdPx
            && dy > absDx * 1.5f
            && isNearAnchorHorizontal(x, 0.25f)) {
          mDeleteSwipeTriggered = true;
          mGestureActive = true;
          mDiscardEvent = true;
          mWaitForTouchUp = false;
          mLongPressTimer.removeTimer();
          if (null != mSkv) mSkv.resetKeyPress(0);
          ime.handleDeleteGestureDown();
        } else if (-dx >= mDeleteWordThresholdPx
            && -dx > absDy * 1.5f
            && isNearAnchorVertical(y, 0.25f)) {
          mDeleteSwipeTriggered = true;
          mGestureActive = true;
          mDiscardEvent = true;
          mWaitForTouchUp = false;
          mLongPressTimer.removeTimer();
          if (null != mSkv) mSkv.resetKeyPress(0);
          ime.handleDeleteWordGesture();
        }
      }
      // Absorb movement on the delete key so it does not slide onto another
      // key before the swipe threshold is reached.
      return true;
    }
    return false;
  }

  private void responseKeyEvent(SoftKey sKey) {
    if (null == sKey) return;
    ((PinyinIME) mService).responseSoftKeyEvent(sKey);
    return;
  }

  private SoftKeyboardView inKeyboardView(int x, int y, int positionInParent[]) {
    if (mPopupSkbShow) {
      if (mPopupX <= x
          && mPopupX + mPopupSkb.getWidth() > x
          && mPopupY <= y
          && mPopupY + mPopupSkb.getHeight() > y) {
        positionInParent[0] = mPopupX;
        positionInParent[1] = mPopupY;
        mPopupSkbView.setOffsetToSkbContainer(positionInParent);
        return mPopupSkbView;
      }
      return null;
    }

    return mMajorView;
  }

  private void popupSymbols() {
    int popupResId = mSoftKeyDown.getPopupResId();
    if (popupResId > 0) {
      int skbContainerWidth = getWidth();
      int skbContainerHeight = getHeight();
      // The paddings of the background are not included.
      int miniSkbWidth = (int) (skbContainerWidth * 0.8);
      int miniSkbHeight = (int) (skbContainerHeight * 0.23);

      SkbPool skbPool = SkbPool.getInstance();
      SoftKeyboard skb =
          skbPool.getSoftKeyboard(popupResId, popupResId, miniSkbWidth, miniSkbHeight, mContext);
      if (null == skb) return;

      mPopupX = (skbContainerWidth - skb.getSkbTotalWidth()) / 2;
      mPopupY = (skbContainerHeight - skb.getSkbTotalHeight()) / 2;

      if (null == mPopupSkbView) {
        mPopupSkbView = new SoftKeyboardView(mContext, null);
        //mPopupSkbView.onMeasure(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        mPopupSkbView.measure(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
      }
      mPopupSkbView.setOnTouchListener(this);
      mPopupSkbView.setSoftKeyboard(skb);
      mPopupSkbView.setBalloonHint(mBalloonOnKey, mBalloonPopup, true);

      mPopupSkb.setContentView(mPopupSkbView);
      mPopupSkb.setWidth(
          skb.getSkbCoreWidth() + mPopupSkbView.getPaddingLeft() + mPopupSkbView.getPaddingRight());
      mPopupSkb.setHeight(skb.getSkbCoreHeight()
          + mPopupSkbView.getPaddingTop()
          + mPopupSkbView.getPaddingBottom());

      getLocationInWindow(mXyPosTmp);
      mPopupSkb.showAtLocation(this, Gravity.NO_GRAVITY, mPopupX, mPopupY + mXyPosTmp[1]);
      mPopupSkbShow = true;
      mPopupSkbNoResponse = true;
      // Invalidate itself to dim the current soft keyboards.
      dimSoftKeyboard(true);
      resetKeyPress(0);
    }
  }

  private void dimSoftKeyboard(boolean dimSkb) {
    mMajorView.dimSoftKeyboard(dimSkb);
  }

  private void dismissPopupSkb() {
    mPopupSkb.dismiss();
    mPopupSkbShow = false;
    dimSoftKeyboard(false);
    resetKeyPress(0);
  }

  private void resetKeyPress(long delay) {
    mLongPressTimer.removeTimer();

    if (null != mSkv) {
      mSkv.resetKeyPress(delay);
    }
  }

  public boolean handleBack(boolean realAction) {
    if (mPopupSkbShow) {
      if (!realAction) return true;

      dismissPopupSkb();
      mDiscardEvent = true;
      return true;
    }
    return false;
  }

  public void dismissPopups() {
    handleBack(true);
    resetKeyPress(0);
  }

  @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
    Environment env = Environment.getInstance();
    int measuredWidth = getKeyboardWidth();
    int measuredHeight = getPaddingTop();
    measuredHeight += env.getSkbHeight();
    widthMeasureSpec = MeasureSpec.makeMeasureSpec(measuredWidth, MeasureSpec.EXACTLY);
    heightMeasureSpec = MeasureSpec.makeMeasureSpec(measuredHeight, MeasureSpec.EXACTLY);
    super.onMeasure(widthMeasureSpec, heightMeasureSpec);
  }

  @Override public boolean onTouchEvent(MotionEvent event) {
    super.onTouchEvent(event);

    if (mSkbFlipper.isFlipping()) {
      resetKeyPress(0);
      return true;
    }

    int x = (int) event.getX();
    int y = (int) event.getY();

    if (event.getAction() == MotionEvent.ACTION_MOVE
        && handleKeyGestureMove(x, y)) {
      return true;
    }

    // Ignore short-distance movement event to get better performance.
    if (event.getAction() == MotionEvent.ACTION_MOVE) {
      if (Math.abs(x - mXLast) <= mMoveTolerance && Math.abs(y - mYLast) <= mMoveTolerance) {
        return true;
      }
    }

    mXLast = x;
    mYLast = y;

    switch (event.getAction()) {
      case MotionEvent.ACTION_DOWN:
        resetKeyPress(0);

        mWaitForTouchUp = true;
        mDiscardEvent = false;
        mXLast = x;
        mYLast = y;

        mSkv = null;
        mSoftKeyDown = null;
        mSkv = inKeyboardView(x, y, mSkvPosInContainer);
        if (null != mSkv) {
          mSoftKeyDown =
              mSkv.onKeyPress(x - mSkvPosInContainer[0], y - mSkvPosInContainer[1], mLongPressTimer,
                  false);
        }
        beginKeyGesture(x, y, mSoftKeyDown);
        break;

      case MotionEvent.ACTION_MOVE:
        if (mDiscardEvent) {
          resetKeyPress(0);
          break;
        }

        if (mPopupSkbShow && mPopupSkbNoResponse) {
          break;
        }

        // Plain character keys are anchored to ACTION_DOWN: during fast
        // typing, a few pixels of finger drift or lift angle must NOT switch
        // to a neighboring key or drop the tap. Only deliberate gestures
        // (handled above) or a real slide into another key re-target.
        if (KEY_GESTURE_NONE == mKeyGesture && null != mSoftKeyDown
            && null != mGestureKey && mSoftKeyDown == mGestureKey) {
          float dxTap = x - mGestureDownX;
          float dyTap = y - mGestureDownY;
          if (Math.abs(dxTap) <= mTapKeySlopPx && Math.abs(dyTap) <= mTapKeySlopPx) {
            break;
          }
        }

        if (x < 0 || x >= getWidth() || y < 0 || y >= getHeight()) {
          break;
        }

        SoftKeyboardView skv = inKeyboardView(x, y, mSkvPosInContainer);
        if (null != skv) {
          if (skv != mSkv) {
            mSkv = skv;
            SoftKey pressed = mSkv.onKeyPress(
                x - mSkvPosInContainer[0], y - mSkvPosInContainer[1],
                mLongPressTimer, true);
            if (null != pressed) mSoftKeyDown = pressed;
          } else if (null != mSkv) {
            SoftKey moved = mSkv.onKeyMove(
                x - mSkvPosInContainer[0], y - mSkvPosInContainer[1]);
            if (null != moved) {
              mSoftKeyDown = moved;
            } else {
              // A transient gap or leaving the keyboard rows must not turn
              // an otherwise valid tap into a discarded touch.
              resetKeyPress(0);
            }
          }
        }
        break;

      case MotionEvent.ACTION_UP:
        mWaitForTouchUp = false;
        if (mDiscardEvent) {
          resetKeyPress(0);
          cancelKeyGesture();
          break;
        }

        // The view which got the {@link MotionEvent#ACTION_DOWN} event is
        // always used to handle this event. Resolve the key at the release
        // point as well, so a tap that drifts a few pixels across a key edge
        // still produces input instead of being dropped.
        SoftKey releasedKey = null;
        if (null != mSkv && (KEY_GESTURE_NONE != mKeyGesture
            || Math.abs(x - mGestureDownX) > mTapKeySlopPx
            || Math.abs(y - mGestureDownY) > mTapKeySlopPx)) {
          releasedKey = mSkv.onKeyRelease(
              x - mSkvPosInContainer[0], y - mSkvPosInContainer[1]);
        } else if (null != mSkv) {
          // A normal tap: clear press highlight without re-resolving the
          // release coordinate to a different key.
          mSkv.resetKeyPress(0);
        }

        SoftKey keyToResponse = null != releasedKey ? releasedKey : mSoftKeyDown;
        // The delete and space keys absorb movement for their gestures; never
        // let their release point resolve to a neighboring character key.
        if ((KEY_GESTURE_DELETE == mKeyGesture && !mDeleteSwipeTriggered
                || KEY_GESTURE_SPACE == mKeyGesture && !mGestureActive)
            && null != mGestureKey) {
          keyToResponse = mGestureKey;
        }

        if (!mPopupSkbShow || !mPopupSkbNoResponse) {
          responseKeyEvent(keyToResponse);
        }

        if (mSkv == mPopupSkbView && !mPopupSkbNoResponse) {
          dismissPopupSkb();
        }
        mPopupSkbNoResponse = false;
        cancelKeyGesture();
        break;

      case MotionEvent.ACTION_CANCEL:
        cancelKeyGesture();
        resetKeyPress(0);
        break;
    }

    if (null == mSkv) {
      return false;
    }

    return true;
  }

  // Function for interface OnTouchListener, it is used to handle touch events
  // which will be delivered to the popup soft keyboard view.
  public boolean onTouch(View v, MotionEvent event) {
    // Translate the event to fit to the container.
    MotionEvent newEv =
        MotionEvent.obtain(event.getDownTime(), event.getEventTime(), event.getAction(),
            event.getX() + mPopupX, event.getY() + mPopupY, event.getPressure(), event.getSize(),
            event.getMetaState(), event.getXPrecision(), event.getYPrecision(), event.getDeviceId(),
            event.getEdgeFlags());
    try {
      return onTouchEvent(newEv);
    } finally {
      newEv.recycle();
    }
  }

  public class LongPressTimer extends Handler implements Runnable {
    /**
     * When user presses a key for a long time, the timeout interval to
     * generate first {@link #LONG_PRESS_KEYNUM1} key events.
     */
    public static final int LONG_PRESS_TIMEOUT1 = 500;

    /**
     * When user presses a key for a long time, after the first
     * {@link #LONG_PRESS_KEYNUM1} key events, this timeout interval will be
     * used.
     */
    private static final int LONG_PRESS_TIMEOUT2 = 100;

    /**
     * When user presses a key for a long time, after the first
     * {@link #LONG_PRESS_KEYNUM2} key events, this timeout interval will be
     * used.
     */
    private static final int LONG_PRESS_TIMEOUT3 = 100;

    /**
     * When user presses a key for a long time, after the first
     * {@link #LONG_PRESS_KEYNUM1} key events, timeout interval
     * {@link #LONG_PRESS_TIMEOUT2} will be used instead.
     */
    public static final int LONG_PRESS_KEYNUM1 = 1;

    /**
     * When user presses a key for a long time, after the first
     * {@link #LONG_PRESS_KEYNUM2} key events, timeout interval
     * {@link #LONG_PRESS_TIMEOUT3} will be used instead.
     */
    public static final int LONG_PRESS_KEYNUM2 = 3;

    SkbContainer mSkbContainer;

    private int mResponseTimes = 0;

    public LongPressTimer(SkbContainer skbContainer) {
      mSkbContainer = skbContainer;
    }

    public void startTimer() {
      postAtTime(this, SystemClock.uptimeMillis() + LONG_PRESS_TIMEOUT1);
      mResponseTimes = 0;
    }

    public boolean removeTimer() {
      removeCallbacks(this);
      return true;
    }

    public void run() {
      if (mWaitForTouchUp) {
        mResponseTimes++;
        if (mSoftKeyDown.repeatable()) {
          if (mSoftKeyDown.isUserDefKey()) {
            if (1 == mResponseTimes) {
              if (mInputModeSwitcher.tryHandleLongPressSwitch(mSoftKeyDown.getKeyCode())) {
                mDiscardEvent = true;
                resetKeyPress(0);
              }
            }
          } else {
            responseKeyEvent(mSoftKeyDown);
            long timeout;
            if (mResponseTimes < LONG_PRESS_KEYNUM1) {
              timeout = LONG_PRESS_TIMEOUT1;
            } else if (mResponseTimes < LONG_PRESS_KEYNUM2) {
              timeout = LONG_PRESS_TIMEOUT2;
            } else {
              timeout = LONG_PRESS_TIMEOUT3;
            }
            postAtTime(this, SystemClock.uptimeMillis() + timeout);
          }
        } else {
          if (1 == mResponseTimes) {
            popupSymbols();
          }
        }
      }
    }
  }
}
