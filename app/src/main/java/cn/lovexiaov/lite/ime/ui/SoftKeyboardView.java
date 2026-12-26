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
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Paint.FontMetricsInt;
import android.graphics.Typeface;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.os.Vibrator;
import android.util.AttributeSet;
import android.view.KeyEvent;
import android.view.View;

import cn.lovexiaov.lite.ime.R;
import cn.lovexiaov.lite.ime.common.Environment;
import cn.lovexiaov.lite.ime.setting.Settings;
import cn.lovexiaov.lite.ime.skb.SoftKey;
import cn.lovexiaov.lite.ime.skb.SoftKeyType;
import cn.lovexiaov.lite.ime.skb.SoftKeyboard;
import cn.lovexiaov.lite.ime.skb.SoftKeyboard.KeyRow;
import cn.lovexiaov.lite.ime.common.SoundManager;

import java.util.List;

/**
 * Class used to show a soft keyboard.
 *
 * A soft keyboard view should not handle touch event itself, because we do bias
 * correction, need a global strategy to map an event into a proper view to
 * achieve better user experience.
 */
public class SoftKeyboardView extends View {
  /**
   * The definition of the soft keyboard for the current this soft keyboard
   * view.
   */
  private SoftKeyboard mSoftKeyboard;

  /**
   * The floating key-popup balloon is a separate PopupWindow that has to be
   * shown/updated/removed around every key press. Toggling that window while
   * a touch gesture is being dispatched makes fast typing drop key-up events
   * on some Android ROMs, so the popup balloon is disabled by default and
   * the pressed-key highlight is drawn directly inside this view instead.
   */
  private static final boolean SHOW_POPUP_BALLOON = false;

  /**
   * The popup balloon hint for key press/release.
   */
  private BalloonHint mBalloonPopup;

  /**
   * The on-key balloon hint for key press/release. If it is null, on-key
   * highlight will be drawn on th soft keyboard view directly.
   */
  private BalloonHint mBalloonOnKey;

  /** Used to play key sounds. */
  private SoundManager mSoundManager;

  /** The last key pressed. */
  private SoftKey mSoftKeyDown;

  /** Used to indicate whether the user is holding on a key. */
  private boolean mKeyPressed = false;

  /**
   * The location offset of the view to the keyboard container.
   */
  private int mOffsetToSkbContainer[] = new int[2];

  /**
   * The location of the desired hint view to the keyboard container.
   */
  private int mHintLocationToSkbContainer[] = new int[2];

  /**
   * Text size for normal key.
   */
  private int mNormalKeyTextSize;

  /**
   * Text size for function key.
   */
  private int mFunctionKeyTextSize;

  /**
   * Long press timer used to response long-press.
   */
  private SkbContainer.LongPressTimer mLongPressTimer;

  /**
   * Repeated events for long press
   */
  private boolean mRepeatForLongPress = false;

  /**
   * If this parameter is true, the balloon will never be dismissed even if
   * user moves a lot from the pressed point.
   */
  private boolean mMovingNeverHidePopupBalloon = false;

  /** Vibration for key press. */
  private Vibrator mVibrator;

  /** Vibration pattern for key press. */
  protected long[] mVibratePattern = new long[] { 1, 20 };

  /**
   * The dirty rectangle used to mark the area to re-draw during key press and
   * release. Currently, whenever we can invalidate(Rect), view will call
   * onDraw() and we MUST draw the whole view. This dirty information is for
   * future use.
   */
  private Rect mDirtyRect = new Rect();
  // Android may deliver a full invalidate() through invalidate(Rect) covering
  // the whole view (layout, IME mode switch, window animation). Clipping to a
  // key rect in those cases blanks the keyboard. Partial redraw is disabled
  // until we can distinguish key-only invalidation reliably.
  private static final boolean ENABLE_PARTIAL_REDRAW = false;
  private boolean mDirtyRectNeedsFullRedraw = true;

  private Paint mPaint;
  private FontMetricsInt mFmi;
  private boolean mDimSkb;
  private int mSwipeHintColor;

  private Context mContext;

  /** Density-scaled dead zone around the pressed key for drift tolerance. */
  private final int mTouchTolerance;

  public SoftKeyboardView(Context context, AttributeSet attrs) {
    super(context, attrs);
    mContext = context;
    mTouchTolerance = Math.max(4,
        Math.round(4f * context.getResources().getDisplayMetrics().density));

    mSoundManager = SoundManager.getInstance(mContext);

    mPaint = new Paint();
    mPaint.setAntiAlias(true);
    mPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
    mFmi = mPaint.getFontMetricsInt();
    mSwipeHintColor = context.getResources().getColor(R.color.footnote_color);
  }

  public boolean setSoftKeyboard(SoftKeyboard softSkb) {
    if (null == softSkb) {
      return false;
    }
    mSoftKeyboard = softSkb;
    Drawable bg = softSkb.getSkbBackground();
    if (null != bg) setBackgroundDrawable(bg);
    return true;
  }

  public SoftKeyboard getSoftKeyboard() {
    return mSoftKeyboard;
  }

  public void resizeKeyboard(int skbWidth, int skbHeight) {
    mSoftKeyboard.setSkbCoreSize(skbWidth, skbHeight);
  }

  public void setBalloonHint(BalloonHint balloonOnKey, BalloonHint balloonPopup,
      boolean movingNeverHidePopup) {
    mBalloonOnKey = balloonOnKey;
    mBalloonPopup = balloonPopup;
    mMovingNeverHidePopupBalloon = movingNeverHidePopup;
  }

  public void setOffsetToSkbContainer(int offsetToSkbContainer[]) {
    mOffsetToSkbContainer[0] = offsetToSkbContainer[0];
    mOffsetToSkbContainer[1] = offsetToSkbContainer[1];
  }

  @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
    int measuredWidth = 0;
    int measuredHeight = 0;
    if (null != mSoftKeyboard) {
      measuredWidth = mSoftKeyboard.getSkbCoreWidth();
      measuredHeight = mSoftKeyboard.getSkbCoreHeight();
      measuredWidth += mPaddingLeft + mPaddingRight;
      measuredHeight += mPaddingTop + mPaddingBottom;
    }
    setMeasuredDimension(measuredWidth, measuredHeight);
  }

  private void showBalloon(BalloonHint balloon, int balloonLocationToSkb[], boolean movePress) {
    long delay = BalloonHint.TIME_DELAY_SHOW;
    if (movePress) delay = 0;
    if (balloon.needForceDismiss()) {
      balloon.delayedDismiss(0);
    }
    if (!balloon.isShowing()) {
      balloon.delayedShow(delay, balloonLocationToSkb);
    } else {
      balloon.delayedUpdate(delay, balloonLocationToSkb, balloon.getWidth(), balloon.getHeight());
    }
  }

  public void resetKeyPress(long balloonDelay) {
    if (!mKeyPressed) return;
    mKeyPressed = false;
    if (null != mBalloonOnKey) {
      mBalloonOnKey.delayedDismiss(balloonDelay);
    } else {
      if (null != mSoftKeyDown) {
        if (mDirtyRect.isEmpty()) {
          mDirtyRect.set(mSoftKeyDown.mLeft, mSoftKeyDown.mTop, mSoftKeyDown.mRight,
              mSoftKeyDown.mBottom);
        }
        invalidate(mDirtyRect);
      } else {
        invalidate();
      }
    }
    if (null != mBalloonPopup) {
      mBalloonPopup.delayedDismiss(balloonDelay);
    }
  }

  // If movePress is true, means that this function is called because user
  // moves his finger to this button. If movePress is false, means that this
  // function is called when user just presses this key.
  public SoftKey onKeyPress(int x, int y, SkbContainer.LongPressTimer longPressTimer,
      boolean movePress) {
    mKeyPressed = false;
    boolean moveWithinPreviousKey = false;
    if (movePress) {
      SoftKey newKey = mSoftKeyboard.mapToKey(x, y);
      if (newKey == mSoftKeyDown) moveWithinPreviousKey = true;
      mSoftKeyDown = newKey;
    } else {
      mSoftKeyDown = mSoftKeyboard.mapToKey(x, y);
    }
    if (moveWithinPreviousKey || null == mSoftKeyDown) return mSoftKeyDown;
    mKeyPressed = true;

    if (!movePress) {
      tryPlayKeyDown();
      tryVibrate();
    }

    mLongPressTimer = longPressTimer;

    if (!movePress) {
      if (mSoftKeyDown.getPopupResId() > 0 || mSoftKeyDown.repeatable()) {
        mLongPressTimer.startTimer();
      }
    } else {
      mLongPressTimer.removeTimer();
    }

    int desired_width;
    int desired_height;
    float textSize;
    Environment env = Environment.getInstance();

    if (null != mBalloonOnKey) {
      Drawable keyHlBg = mSoftKeyDown.getKeyHlBg();
      mBalloonOnKey.setBalloonBackground(keyHlBg);

      // Prepare the on-key balloon
      int keyXMargin = mSoftKeyboard.getKeyXMargin();
      int keyYMargin = mSoftKeyboard.getKeyYMargin();
      desired_width = mSoftKeyDown.width() - 2 * keyXMargin;
      desired_height = mSoftKeyDown.height() - 2 * keyYMargin;
      textSize =
          env.getKeyTextSize(SoftKeyType.KEYTYPE_ID_NORMAL_KEY != mSoftKeyDown.mKeyType.mKeyTypeId);
      Drawable icon = mSoftKeyDown.getKeyIcon();
      if (null != icon) {
        mBalloonOnKey.setBalloonConfig(icon, desired_width, desired_height);
      } else {
        mBalloonOnKey.setBalloonConfig(mSoftKeyDown.getKeyLabel(), textSize, true,
            mSoftKeyDown.getColorHl(), desired_width, desired_height);
      }

      mHintLocationToSkbContainer[0] =
          mPaddingLeft + mSoftKeyDown.mLeft - (mBalloonOnKey.getWidth() - mSoftKeyDown.width()) / 2;
      mHintLocationToSkbContainer[0] += mOffsetToSkbContainer[0];
      mHintLocationToSkbContainer[1] =
          mPaddingTop + (mSoftKeyDown.mBottom - keyYMargin) - mBalloonOnKey.getHeight();
      mHintLocationToSkbContainer[1] += mOffsetToSkbContainer[1];
      showBalloon(mBalloonOnKey, mHintLocationToSkbContainer, movePress);
    } else {
      mDirtyRect.union(mSoftKeyDown.mLeft, mSoftKeyDown.mTop, mSoftKeyDown.mRight,
          mSoftKeyDown.mBottom);
      invalidate(mDirtyRect);
    }

    // Prepare the popup balloon
    if (SHOW_POPUP_BALLOON && null != mBalloonPopup && mSoftKeyDown.needBalloon()) {
      Drawable balloonBg = mSoftKeyboard.getBalloonBackground();
      mBalloonPopup.setBalloonBackground(balloonBg);

      desired_width = mSoftKeyDown.width() + env.getKeyBalloonWidthPlus();
      desired_height = mSoftKeyDown.height() + env.getKeyBalloonHeightPlus();
      textSize = env.getBalloonTextSize(
          SoftKeyType.KEYTYPE_ID_NORMAL_KEY != mSoftKeyDown.mKeyType.mKeyTypeId);
      Drawable iconPopup = mSoftKeyDown.getKeyIconPopup();
      if (null != iconPopup) {
        mBalloonPopup.setBalloonConfig(iconPopup, desired_width, desired_height);
      } else {
        mBalloonPopup.setBalloonConfig(mSoftKeyDown.getKeyLabel(), textSize,
            mSoftKeyDown.needBalloon(), mSoftKeyDown.getColorBalloon(), desired_width,
            desired_height);
      }

      // The position to show.
      mHintLocationToSkbContainer[0] = mPaddingLeft
          + mSoftKeyDown.mLeft
          + -(mBalloonPopup.getWidth() - mSoftKeyDown.width()) / 2;
      mHintLocationToSkbContainer[0] += mOffsetToSkbContainer[0];
      mHintLocationToSkbContainer[1] = mPaddingTop + mSoftKeyDown.mTop - mBalloonPopup.getHeight();
      mHintLocationToSkbContainer[1] += mOffsetToSkbContainer[1];
      showBalloon(mBalloonPopup, mHintLocationToSkbContainer, movePress);
    } else if (null != mBalloonPopup) {
      mBalloonPopup.delayedDismiss(0);
    }

    if (mRepeatForLongPress) longPressTimer.startTimer();
    return mSoftKeyDown;
  }

  public SoftKey onKeyRelease(int x, int y) {
    mKeyPressed = false;
    if (null == mSoftKeyDown) return null;

    mLongPressTimer.removeTimer();

    if (null != mBalloonOnKey) {
      mBalloonOnKey.delayedDismiss(BalloonHint.TIME_DELAY_DISMISS);
    } else {
      mDirtyRect.union(mSoftKeyDown.mLeft, mSoftKeyDown.mTop, mSoftKeyDown.mRight,
          mSoftKeyDown.mBottom);
      invalidate(mDirtyRect);
    }

    if (SHOW_POPUP_BALLOON && null != mBalloonPopup && mSoftKeyDown.needBalloon()) {
      mBalloonPopup.delayedDismiss(BalloonHint.TIME_DELAY_DISMISS);
    }

    int vx = x - mPaddingLeft;
    int vy = y - mPaddingTop;
    if (mSoftKeyDown.moveWithinKey(vx, vy, mTouchTolerance, mTouchTolerance)) {
      return mSoftKeyDown;
    }

    // Finger drifted off the highlighted key before lifting. Resolve the
    // key under the release point when it is still inside the keyboard so a
    // slightly sloppy tap is not dropped.
    if (null != mSoftKeyboard
        && vx >= 0
        && vy >= 0
        && vx < mSoftKeyboard.getSkbCoreWidth()
        && vy < mSoftKeyboard.getSkbCoreHeight()) {
      SoftKey releaseKey = mSoftKeyboard.mapToKey(vx, vy);
      if (null != releaseKey && releaseKey != mSoftKeyDown) {
        mDirtyRect.union(releaseKey.mLeft, releaseKey.mTop, releaseKey.mRight,
            releaseKey.mBottom);
        invalidate(mDirtyRect);
        return releaseKey;
      }
    }
    return null;
  }

  public SoftKey onKeyMove(int x, int y) {
    if (null == mSoftKeyDown) return null;

    if (mSoftKeyDown.moveWithinKey(x - mPaddingLeft, y - mPaddingTop,
        mTouchTolerance, mTouchTolerance)) {
      return mSoftKeyDown;
    }

    // If the finger drifted outside all key rows (e.g. above the top row at
    // the keyboard edge), keep the current key instead of dropping the tap.
    if (null == mSoftKeyboard.mapToKey(x, y)) {
      return mSoftKeyDown;
    }

    // The current key needs to be updated.
    mDirtyRect.union(mSoftKeyDown.mLeft, mSoftKeyDown.mTop, mSoftKeyDown.mRight,
        mSoftKeyDown.mBottom);

    if (mRepeatForLongPress) {
      if (mMovingNeverHidePopupBalloon) {
        return onKeyPress(x, y, mLongPressTimer, true);
      }

      if (null != mBalloonOnKey) {
        mBalloonOnKey.delayedDismiss(0);
      } else {
        invalidate(mDirtyRect);
      }

      if (SHOW_POPUP_BALLOON && null != mBalloonPopup && mSoftKeyDown.needBalloon()) {
        mBalloonPopup.delayedDismiss(0);
      }

      if (null != mLongPressTimer) {
        mLongPressTimer.removeTimer();
      }
      return onKeyPress(x, y, mLongPressTimer, true);
    } else {
      // When user moves between keys, repeated response is disabled.
      return onKeyPress(x, y, mLongPressTimer, true);
    }
  }

  private void tryVibrate() {
    if (!Settings.getVibrate()) {
      return;
    }
    if (mVibrator == null) {
      mVibrator = (Vibrator) getContext().getSystemService(Context.VIBRATOR_SERVICE);
    }
    if (null != mVibrator && mVibrator.hasVibrator()) {
      mVibrator.vibrate(mVibratePattern, -1);
    }
  }

  private void tryPlayKeyDown() {
    if (Settings.getKeySound()) {
      mSoundManager.playKeyDown();
    }
  }

  public void dimSoftKeyboard(boolean dimSkb) {
    mDimSkb = dimSkb;
    invalidate();
  }

  @Override protected void onDraw(Canvas canvas) {
    if (null == mSoftKeyboard) {
      // Never leave a blank KeyboardView when the keyboard has not been
      // loaded yet or after a layout/state transition; paint the background
      // so the IME degrades to a neutral strip instead of an empty screen.
      Drawable bg = getBackground();
      if (null != bg) {
        bg.setBounds(0, 0, getWidth(), getHeight());
        bg.draw(canvas);
      }
      return;
    }

    Environment env = Environment.getInstance();
    mNormalKeyTextSize = env.getKeyTextSize(false);
    mFunctionKeyTextSize = env.getKeyTextSize(true);

    // Partial redraw only when the dirty rect comes from a key press/unpress.
    // Any full invalidate() (layout, dim, mode switch) clears the dirty rect
    // and must redraw the entire keyboard; otherwise stale key regions remain.
    Rect dirty = new Rect(mDirtyRect);
    boolean partial = ENABLE_PARTIAL_REDRAW && !dirty.isEmpty()
        && !mDirtyRectNeedsFullRedraw;
    canvas.save();
    canvas.translate(mPaddingLeft, mPaddingTop);
    if (partial) {
      canvas.clipRect(dirty);
    }

    int rowNum = mSoftKeyboard.getRowNum();
    int keyXMargin = mSoftKeyboard.getKeyXMargin();
    int keyYMargin = mSoftKeyboard.getKeyYMargin();
    for (int row = 0; row < rowNum; row++) {
      KeyRow keyRow = mSoftKeyboard.getKeyRowForDisplay(row);
      if (null == keyRow) continue;
      List<SoftKey> softKeys = keyRow.mSoftKeys;
      int keyNum = softKeys.size();
      for (int i = 0; i < keyNum; i++) {
        SoftKey softKey = softKeys.get(i);
        if (partial && !dirty.intersects(softKey.mLeft, softKey.mTop,
            softKey.mRight, softKey.mBottom)) continue;
        if (SoftKeyType.KEYTYPE_ID_NORMAL_KEY == softKey.mKeyType.mKeyTypeId) {
          mPaint.setTextSize(mNormalKeyTextSize);
        } else {
          mPaint.setTextSize(mFunctionKeyTextSize);
        }
        drawSoftKey(canvas, softKey, keyXMargin, keyYMargin);
      }
    }

    if (mDimSkb) {
      mPaint.setColor(0xa0000000);
      canvas.drawRect(0, 0, getWidth(), getHeight(), mPaint);
    }

    canvas.restore();
    mDirtyRect.setEmpty();
    mDirtyRectNeedsFullRedraw = true;
  }

  private void drawSoftKey(Canvas canvas, SoftKey softKey, int keyXMargin, int keyYMargin) {
    Drawable bg;
    int textColor;
    float restoreTextSize = mPaint.getTextSize();
    if (mKeyPressed && softKey == mSoftKeyDown) {
      bg = softKey.getKeyHlBg();
      textColor = softKey.getColorHl();
    } else {
      bg = softKey.getKeyBg();
      textColor = softKey.getColor();
    }

    if (null != bg) {
      bg.setBounds(softKey.mLeft + keyXMargin, softKey.mTop + keyYMargin,
          softKey.mRight - keyXMargin, softKey.mBottom - keyYMargin);
      bg.draw(canvas);
    }

    String keyLabel = softKey.getKeyLabel();
    Drawable keyIcon = softKey.getKeyIcon();
    if (null != keyIcon) {
      Drawable icon = keyIcon;
      // New glyph bitmaps carry their final ink/accent/white colours, so draw
      // them directly instead of tinting them with the key label colour.
      int iconWidth = icon.getIntrinsicWidth();
      int iconHeight = icon.getIntrinsicHeight();
      int marginLeft = (softKey.width() - iconWidth) / 2;
      int marginTop = (softKey.height() - iconHeight) / 2;
      icon.setBounds(softKey.mLeft + marginLeft, softKey.mTop + marginTop,
          softKey.mLeft + marginLeft + iconWidth, softKey.mTop + marginTop + iconHeight);
      icon.draw(canvas);
    } else if (null != keyLabel) {
      mPaint.setColor(textColor);
      // Two-character labels (e.g. 空格 / 删除) can be wider than the key
      // itself; shrink them just enough to fit inside the padded cell.
      float available = softKey.width() - 2 * keyXMargin;
      float originalSize = mPaint.getTextSize();
      float textWidth = mPaint.measureText(keyLabel);
      if (textWidth > available && textWidth > 0) {
        mPaint.setTextSize(originalSize * available / textWidth);
        textWidth = mPaint.measureText(keyLabel);
      }
      FontMetricsInt fm = mPaint.getFontMetricsInt();
      float x = softKey.mLeft + (softKey.width() - textWidth) / 2.0f;
      String subLabel = softKey.getSubLabel();
      if (null != subLabel && subLabel.length() > 0) {
        // Main label sits slightly high so the small letter group can sit
        // below it, e.g. phone keypad "2" with "ABC".
        float mainBaseline =
            softKey.mTop + softKey.height() * 0.46f - (fm.ascent + fm.descent) / 2.0f;
        canvas.drawText(keyLabel, x, mainBaseline, mPaint);
        float density = getResources().getDisplayMetrics().density;
        float subSize = Math.max(originalSize * 0.40f, 8f * density);
        mPaint.setTextSize(subSize);
        float subWidth = mPaint.measureText(subLabel);
        float subX = softKey.mLeft + (softKey.width() - subWidth) / 2.0f;
        FontMetricsInt subFm = mPaint.getFontMetricsInt();
        float subBaseline =
            softKey.mTop + softKey.height() * 0.83f - (subFm.ascent + subFm.descent) / 2.0f;
        canvas.drawText(subLabel, subX, subBaseline, mPaint);
      } else {
        float baseline =
            softKey.mTop + (softKey.height() - (fm.ascent + fm.descent)) / 2.0f;
        canvas.drawText(keyLabel, x, baseline, mPaint);
      }
      mPaint.setTextSize(originalSize);
    }

    // Top-right small digit superscript on Q..P (WeChat-style), when enabled.
    if (null != keyLabel && keyLabel.length() == 1
        && Character.isLetter(keyLabel.charAt(0))
        && Character.isUpperCase(keyLabel.charAt(0))) {
      String num = softKey.getSwipeUpLabel();
      if (null != num && num.length() == 1 && Character.isDigit(num.charAt(0))
          && Settings.isDigitSuperscriptEnabled(getContext())) {
        float density = getResources().getDisplayMetrics().density;
        float numSize = Math.max(mNormalKeyTextSize * 0.40f, 8f * density);
        mPaint.setTextSize(numSize);
        mPaint.setColor(mSwipeHintColor);
        float numWidth = mPaint.measureText(num);
        float numX = softKey.mRight - keyXMargin - 3f * density - numWidth;
        FontMetricsInt numFm = mPaint.getFontMetricsInt();
        float numBaseline = softKey.mTop + keyYMargin + 2f * density - numFm.ascent;
        canvas.drawText(num, numX, numBaseline, mPaint);
        mPaint.setTextSize(restoreTextSize);
      }
    }

    // Subtle left/right slide affordance on the space bar.
    if (softKey.getKeyCode() == KeyEvent.KEYCODE_SPACE
        && Settings.isSpaceSlideHintEnabled(getContext())) {
      float density = getResources().getDisplayMetrics().density;
      float hintSize = Math.max(mNormalKeyTextSize * 0.55f, 10f * density);
      mPaint.setTextSize(hintSize);
      mPaint.setColor(mSwipeHintColor);
      FontMetricsInt hintFm = mPaint.getFontMetricsInt();
      float hintBaseline = softKey.mTop + (softKey.height() - (hintFm.ascent + hintFm.descent)) / 2.0f;
      canvas.drawText("\u2039", softKey.mLeft + 8f * density, hintBaseline, mPaint);
      float rightWidth = mPaint.measureText("\u203a");
      canvas.drawText("\u203a", softKey.mRight - 8f * density - rightWidth, hintBaseline, mPaint);
      mPaint.setTextSize(restoreTextSize);
    }

    // Small top-center hint (WeChat-style) for the character produced by
    // swiping up on the key. Suppressed on Q..P when the top-right digit
    // superscript is already shown, to avoid duplicate numerals.
    String swipeLabel = softKey.getSwipeUpLabel();
    boolean digitSuperscriptShown = null != keyLabel && keyLabel.length() == 1
        && Character.isUpperCase(keyLabel.charAt(0))
        && null != swipeLabel && swipeLabel.length() == 1
        && Character.isDigit(swipeLabel.charAt(0))
        && Settings.isDigitSuperscriptEnabled(getContext());
    if (null != swipeLabel && swipeLabel.length() > 0 && !digitSuperscriptShown) {
      float density = getResources().getDisplayMetrics().density;
      float hintSize = Math.max(mNormalKeyTextSize * 0.42f, 8f * density);
      mPaint.setTextSize(hintSize);
      mPaint.setColor(mSwipeHintColor);
      float pad = 4.5f * density;
      float hintWidth = mPaint.measureText(swipeLabel);
      FontMetricsInt hintFm = mPaint.getFontMetricsInt();
      float hintX = softKey.mLeft + (softKey.width() - hintWidth) / 2.0f;
      float hintBaseline = softKey.mTop + keyYMargin + pad - hintFm.ascent;
      canvas.drawText(swipeLabel, hintX, hintBaseline, mPaint);
      mPaint.setTextSize(restoreTextSize);
    }
  }

  private int mPaddingLeft, mPaddingRight, mPaddingTop, mPaddingBottom;
}
