package com.wellsey.rudder.notify

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.core.content.ContextCompat
import com.wellsey.rudder.R
import com.wellsey.rudder.data.ServiceType

/** Mascots as notification pictures: the character on a soft circle of its colour. */
object MascotIcon {
    private val cache = HashMap<Int, Bitmap>()

    fun res(t: ServiceType?): Int = when (t) {
        ServiceType.SONARR -> R.drawable.mascot_sonarr
        ServiceType.RADARR -> R.drawable.mascot_radarr
        ServiceType.SEERR -> R.drawable.mascot_seerr
        ServiceType.QBITTORRENT -> R.drawable.mascot_qbittorrent
        ServiceType.PROWLARR -> R.drawable.mascot_prowlarr
        ServiceType.JELLYFIN -> R.drawable.mascot_jellyfin
        ServiceType.JELLYSTAT -> R.drawable.mascot_jellystat
        ServiceType.UNRAID -> R.drawable.mascot_unraid
        else -> R.drawable.mascot_rudder
    }

    fun bitmap(ctx: Context, t: ServiceType?): Bitmap? = runCatching {
        val r = res(t)
        cache[r]?.let { return it }
        val size = 192
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val colour = (t?.colour ?: 0xFFFF8A4C).toInt()
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = 0xFF16243A.toInt()
        c.drawCircle(size / 2f, size / 2f, size / 2f, p)
        p.color = (colour and 0x00FFFFFF) or 0x38000000
        c.drawCircle(size / 2f, size / 2f, size / 2f, p)
        val d = ContextCompat.getDrawable(ctx, r)!!
        val inset = (size * 0.06f).toInt()
        d.setBounds(inset, inset, size - inset, size - inset)
        d.draw(c)
        cache[r] = bmp
        bmp
    }.getOrNull()
}
