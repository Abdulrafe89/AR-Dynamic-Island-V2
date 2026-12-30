package com.example.island;

import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

public class Listener extends NotificationListenerService {
    static Listener self;
    @Override public void onListenerConnected() {
        self = this;
        if (IslandService.self != null) IslandService.self.watchMedia();
    }
    @Override public void onListenerDisconnected() { self = null; }
    @Override public void onNotificationPosted(StatusBarNotification s) {
        if (IslandService.self != null) IslandService.self.posted(s);
    }
    @Override public void onNotificationRemoved(StatusBarNotification s) {
        if (IslandService.self != null) IslandService.self.removed(s);
    }
}
