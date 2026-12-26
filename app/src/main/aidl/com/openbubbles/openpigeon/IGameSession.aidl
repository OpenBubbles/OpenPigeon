package com.openbubbles.openpigeon;

import android.os.Bundle;
import com.openbubbles.openpigeon.IUpdateGameSessionCallback;
import com.openbubbles.openpigeon.IMessageUpdatedCallback;

interface IGameSession {
    Bundle getCurrentMessage(String id);
    void updateSession(in Bundle updates, String mySession, IUpdateGameSessionCallback callback);
    void registerCallback(String id, IMessageUpdatedCallback callback, IBinder screen);
    String getSenderUUID(String id);

    void setSuppressNotifications(String id, boolean suppress);

    // screen identifies the open game, so a closing one can't release a session a newer one has opened.
    void lockMsgHandle(String id, IBinder screen);
    void releaseSession(String id, IBinder screen);
    void unlockMsgHandle(String id);
}