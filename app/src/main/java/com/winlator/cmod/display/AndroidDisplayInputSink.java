package com.winlator.cmod.display;

import android.view.KeyEvent;

import androidx.annotation.Nullable;

import com.winlator.cmod.widget.XServerRendererView;
import com.winlator.cmod.winhandler.WinHandler;

public interface AndroidDisplayInputSink extends DisplayInputSink {
    boolean dispatchAndroidKeyEvent(KeyEvent event);

    @Nullable
    WinHandler getWinHandler();

    void setWinHandler(@Nullable WinHandler winHandler);

    @Nullable
    XServerRendererView getRendererView();

    void setRendererView(@Nullable XServerRendererView view);
}
