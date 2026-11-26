/*
 * Copyright (C) 2014 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file except
 * in compliance with the License. You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software distributed under the License
 * is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express
 * or implied. See the License for the specific language governing permissions and limitations under
 * the License.
 */
package com.liskovsoft.smartyoutubetv2.tv.ui.mod.leanback.playerglue.tweaks;

import android.content.Context;
import android.graphics.Rect;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import java.util.ArrayList;

class ControlBar extends LinearLayout {

    public interface OnChildFocusedListener {

        public void onChildFocusedListener(View child, View focused);
    }

    private int mChildMarginFromCenter;
    private OnChildFocusedListener mOnChildFocusedListener;
    // Can't set to static. Because we have two control bars.
    private int mLastFocusIndex = -1;
    // MOD: Sync focus index between rows
    private static int sSharedFocusIndex = -1;
    private boolean mIsSharedFocusEnabled = true;
    private boolean mDefaultFocusToMiddle = true;
    // Klio: the bar starts on this button (play/pause, after the "back" skip button)
    private int mFirstFocusIndex = 0;
    private boolean mFocusRecovery = true;
    // Klio: the buttons in groups across the whole width — a group centred (counted from the end) and one at the end.
    private int mKlioCenterFromEnd = -1;
    private int mKlioRightFromEnd = -1;
    private final java.util.WeakHashMap<View, Integer> mKlioBase = new java.util.WeakHashMap<>();

    public ControlBar(Context context, AttributeSet attrs) {
        super(context, attrs);
        resetFocus(); // MOD: reset global focus index
    }

    public ControlBar(Context context, AttributeSet attrs, int defStyle) {
        super(context, attrs, defStyle);
        resetFocus(); // MOD: reset global focus index
    }

    void setDefaultFocusToMiddle(boolean defaultFocusToMiddle) {
        mDefaultFocusToMiddle = defaultFocusToMiddle;
    }

    void setFirstFocusIndex(int index) {
        mFirstFocusIndex = index;
    }

    /** Klio: the last [rightFromEnd] buttons at the right edge, the one [centerFromEnd] from the end in the middle (-1: none). */
    void setKlioGroups(int centerFromEnd, int rightFromEnd) {
        mKlioCenterFromEnd = centerFromEnd;
        mKlioRightFromEnd = rightFromEnd;
        requestLayout();
    }

    /**
     * Klio: ◀ ▶ go from button to button. With the groups spread apart, Android's own search picked the progress line
     * above (it starts right of ▶) instead of Up next, and ▶ on play / pause seeked instead of moving on.
     */
    @Override
    public View focusSearch(View focused, int direction) {
        if (mKlioRightFromEnd >= 0 && (direction == FOCUS_RIGHT || direction == FOCUS_LEFT)) {
            View child = focused;
            while (child != null && child.getParent() != this) {
                child = child.getParent() instanceof View ? (View) child.getParent() : null;
            }
            int i = child != null ? indexOfChild(child) : -1;
            if (i >= 0) {
                int step = direction == FOCUS_RIGHT ? 1 : -1;
                for (int j = i + step; j >= 0 && j < getChildCount(); j += step) {
                    View next = getChildAt(j);
                    if (next.getVisibility() == VISIBLE) {
                        ArrayList<View> focusables = new ArrayList<>();
                        next.addFocusables(focusables, direction);
                        if (!focusables.isEmpty()) {
                            return focusables.get(0);
                        }
                    }
                }
                return focused; // the end of the bar: stay
            }
        }
        return super.focusSearch(focused, direction);
    }

    private void spreadKlioGroups(int widthMeasureSpec) {
        int n = getChildCount();
        if (mKlioRightFromEnd < 0 || n == 0 || MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.UNSPECIFIED) {
            return;
        }
        int width = MeasureSpec.getSize(widthMeasureSpec) - getPaddingLeft() - getPaddingRight();
        int right = Math.max(0, n - mKlioRightFromEnd);
        int center = mKlioCenterFromEnd > 0 && n - mKlioCenterFromEnd < right ? n - mKlioCenterFromEnd : -1;
        int x = 0;
        for (int i = 0; i < n; i++) {
            View c = getChildAt(i);
            LayoutParams lp = (LayoutParams) c.getLayoutParams();
            // The margin the bar gave it (kept, so a group that moved back doesn't keep an old, wider gap).
            Integer base = mKlioBase.get(c);
            if (base == null || mChildMarginFromCenter > 0 || (i != center && i != right)) {
                base = lp.getMarginStart();
                mKlioBase.put(c, base);
            }
            int margin = base;
            if (i == center) {
                margin = Math.max(margin, width / 2 - c.getMeasuredWidth() / 2 - x);
            } else if (i == right && i > 0) {
                int rest = 0;
                for (int j = i; j < n; j++) {
                    View r = getChildAt(j);
                    rest += r.getMeasuredWidth() + (j > i ? ((LayoutParams) r.getLayoutParams()).getMarginStart() : 0);
                }
                margin = Math.max(margin, width - rest - x);
            } else if (i == right) {
                int rest = 0;
                for (int j = 0; j < n; j++) {
                    View r = getChildAt(j);
                    rest += r.getMeasuredWidth() + (j > 0 ? ((LayoutParams) r.getLayoutParams()).getMarginStart() : 0);
                }
                margin = Math.max(0, width - rest);
            }
            if (margin != lp.getMarginStart()) {
                lp.setMarginStart(margin);
                c.setLayoutParams(lp);
            }
            x += margin + c.getMeasuredWidth();
        }
        setMeasuredDimension(width + getPaddingLeft() + getPaddingRight(), getMeasuredHeight());
    }

    /**
     * MOD: enable/disable focus restoration
     */
    void setFocusRecovery(boolean focusRecovery) {
        mFocusRecovery = focusRecovery;
    }

    /**
     * MOD: synced navigation between rows
     */
    void setSharedFocusEnabled(boolean enabled) {
        mIsSharedFocusEnabled = enabled;
    }

    void resetFocus() {
        setFocusIndex(-1);
    }

    int getDefaultFocusIndex() {
        return mDefaultFocusToMiddle ? getChildCount() / 2 : Math.max(0, Math.min(mFirstFocusIndex, getChildCount() - 1));
    }

    @Override
    protected boolean onRequestFocusInDescendants(int direction, Rect previouslyFocusedRect) {
        if (getChildCount() > 0) {
            // MOD: fix situation when rows have different length
            if (getFocusIndex() >= getChildCount()) {
                setFocusIndex(getChildCount() - 1);
            }

            int index = getFocusIndex() >= 0 && getFocusIndex() < getChildCount()
                    ? getFocusIndex() : getDefaultFocusIndex();

            if (getChildAt(index).requestFocus(direction, previouslyFocusedRect)) {
                return true;
            }
        }
        return super.onRequestFocusInDescendants(direction, previouslyFocusedRect);
    }

    @Override
    public void addFocusables(ArrayList<View> views, int direction, int focusableMode) {
        if ((direction == ViewGroup.FOCUS_UP || direction == ViewGroup.FOCUS_DOWN)) {
            if (getFocusIndex() >= 0 && getFocusIndex() < getChildCount()) {
                views.add(getChildAt(getFocusIndex()));
            } else if (getChildCount() > 0) {
                views.add(getChildAt(getDefaultFocusIndex()));
            }
        } else {
            super.addFocusables(views, direction, focusableMode);
        }
    }

    public void setOnChildFocusedListener(OnChildFocusedListener listener) {
        mOnChildFocusedListener = listener;
    }

    public void setChildMarginFromCenter(int marginFromCenter) {
        mChildMarginFromCenter = marginFromCenter;
    }

    @Override
    public void requestChildFocus(View child, View focused) {
        super.requestChildFocus(child, focused);
        if (mFocusRecovery) {
            setFocusIndex(indexOfChild(child));
        }
        if (mOnChildFocusedListener != null) {
            mOnChildFocusedListener.onChildFocusedListener(child, focused);
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        if (mChildMarginFromCenter <= 0) {
            spreadKlioGroups(widthMeasureSpec);
            return;
        }

        int totalExtraMargin = 0;
        for (int i = 0; i < getChildCount() - 1; i++) {
            View first = getChildAt(i);
            View second = getChildAt(i+1);
            int measuredWidth = first.getMeasuredWidth() + second.getMeasuredWidth();
            int marginStart = mChildMarginFromCenter - measuredWidth / 2;
            LayoutParams lp = (LayoutParams) second.getLayoutParams();
            int extraMargin = marginStart - lp.getMarginStart();
            lp.setMarginStart(marginStart);
            second.setLayoutParams(lp);
            totalExtraMargin += extraMargin;
        }
        setMeasuredDimension(getMeasuredWidth() + totalExtraMargin, getMeasuredHeight());
        spreadKlioGroups(widthMeasureSpec);
    }

    private void setFocusIndex(int index) {
        mLastFocusIndex = index;
        if (index != -1) // don't reset global focus between player launches
            sSharedFocusIndex = index;
    }

    private int getFocusIndex() {
        return mIsSharedFocusEnabled ? sSharedFocusIndex : mLastFocusIndex;
    }
}
