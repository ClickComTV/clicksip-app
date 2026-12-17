package com.clicksip.app

import android.app.Application

class ClickSipApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CallNotifications.createChannels(this)
        LinphoneManager.start(this)
        PushRegistration.refresh(this)
        KeepAliveService.start(this)
    }
}
