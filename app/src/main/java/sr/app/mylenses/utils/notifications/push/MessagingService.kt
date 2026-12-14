package sr.app.mylenses.utils.notifications.push

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import sr.app.mylenses.utils.worker.SyncManager

class MessagingService : FirebaseMessagingService() {

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        if (remoteMessage.data[payloadTaskKey] == payloadUpdateResourcesVal) {
            SyncManager.onPush(applicationContext)
        }
    }
}
