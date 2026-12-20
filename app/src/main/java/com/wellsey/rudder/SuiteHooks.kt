package com.wellsey.rudder

import android.content.Context
import android.content.Intent
import com.wellsey.rudder.data.Secure
import com.wellsey.rudder.ui.theme.Looks
import com.wellsey.rudder.ui.theme.Mode
import org.json.JSONObject

/** What this app adds to its link with Knock-Off. Suite.java checks who's asking. */
object SuiteHooks : SuiteBase() {
    /** Your services are locked with this phone's own key, so they travel separately. */
    override fun secrets(ctx: Context): JSONObject? {
        val locked = ctx.getSharedPreferences("services", Context.MODE_PRIVATE).getString("locked", null) ?: return null
        return JSONObject().put("services", Secure.decrypt(locked))
    }

    override fun restoreSecrets(ctx: Context, o: JSONObject) {
        // Rudder locks this with the new phone's key the first time it opens
        ctx.getSharedPreferences("services", Context.MODE_PRIVATE).edit().putString("list", o.getString("services")).remove("locked").commit()
    }

    override fun look(ctx: Context, mode: Int, accent: Int) {
        if (mode != 0) Looks.setMode(Mode.System)
    }
}
