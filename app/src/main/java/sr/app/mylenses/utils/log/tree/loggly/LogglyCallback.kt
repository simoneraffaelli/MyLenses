package sr.app.mylenses.utils.log.tree.loggly

import okhttp3.Call
import okhttp3.Callback
import okhttp3.Response
import java.io.IOException

class LogglyCallback : Callback {
    override fun onFailure(call: Call, e: IOException) {
        // The request URL contains the token. Never log the exception or send it back to Timber.
        System.err.println("Loggly request failed")
    }

    override fun onResponse(call: Call, response: Response) {
        response.use {
            if (!it.isSuccessful) {
                System.err.println("Loggly request failed with HTTP ${it.code}")
            }
        }
    }
}
