package com.faouzi.tv.player

import android.app.Activity
import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.WindowManager

/** Récepteur « administrateur de l'appareil » : sert uniquement à mettre la Fire TV en veille (droit force-lock). */
class SleepAdmin : DeviceAdminReceiver()

/**
 * Mise en veille de l'appareil quand personne ne répond à « Tu regardes toujours ? ».
 * Fire TV en veille = la TV (ou le projecteur) s'éteint aussi si le HDMI-CEC est activé des deux côtés.
 * Il faut l'avoir autorisé une fois (Réglages › Éteindre la TV si personne ne répond).
 */
object Sleep {
    private fun dpm(ctx: Context) = ctx.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
    private fun admin(ctx: Context) = ComponentName(ctx, SleepAdmin::class.java)

    fun allowed(ctx: Context): Boolean = try { dpm(ctx)?.isAdminActive(admin(ctx)) == true } catch (e: Exception) { false }

    /** Écran système qui demande l'autorisation (null si l'appareil ne le propose pas). */
    fun askIntent(ctx: Context): Intent? {
        val i = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
            .putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, admin(ctx))
            .putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, "FaouziTV met la TV en veille si personne ne répond à « Tu regardes toujours ? ».")
        return if (i.resolveActivity(ctx.packageManager) != null) i else null
    }

    fun disallow(ctx: Context) { try { dpm(ctx)?.removeActiveAdmin(admin(ctx)) } catch (_: Exception) { } }

    /**
     * Met l'appareil en veille. Sans autorisation, l'écran n'est plus gardé allumé : la Fire TV se met
     * en veille toute seule selon ses propres réglages. Vrai si la veille a été demandée tout de suite.
     */
    fun now(activity: Activity?): Boolean {
        val a = activity ?: return false
        if (allowed(a)) try { dpm(a)?.lockNow(); return true } catch (_: Exception) { }
        a.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        return false
    }
}
