package org.telegram.ui;

public interface MainTabsActivityController {
    void setTabsVisible(boolean visible);

    default void setTabsScrollHidden(boolean hidden) {
    }

    default void setTabsPinnedHidden(boolean hidden) {
    }
}
