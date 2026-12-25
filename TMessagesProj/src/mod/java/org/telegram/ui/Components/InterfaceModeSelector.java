package org.telegram.ui.Components;

import android.content.Context;

import org.telegram.messenger.R;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.forkgram.CustomUiConfig;

/** The same explicit mode choice in Settings, the studio and the control center. */
public final class InterfaceModeSelector extends OptionSelector {
    public InterfaceModeSelector(Context context, Utilities.Callback<Integer> onSelect) {
        super(context, onSelect, R.string.CustomStudioModeBasicShort, R.string.CustomStudioModeCustomShort);
    }

    @Override
    protected boolean usePrismActiveRim(int selection) {
        return selection == CustomUiConfig.MODE_CUSTOM;
    }

    public void refresh(int accent, int surface) {
        refresh(CustomUiConfig.getInterfaceMode(), accent, surface);
    }
}
