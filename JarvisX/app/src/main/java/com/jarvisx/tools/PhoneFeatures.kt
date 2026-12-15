package com.jarvisx.tools

import com.jarvisx.BuildConfig

/**
 * The default "safe" build asks for no SMS or call-control permissions (these are what make Google Play Protect
 * flag sideloaded assistants). Calls and messages open the phone's own dialer / messaging app, pre-filled, and
 * you press Call or Send there. The optional "full" build can call and send SMS directly after confirmation.
 */
object PhoneFeatures {
    val direct: Boolean = BuildConfig.DIRECT_PHONE
    val callPermissions: List<String> = if (direct) listOf("android.permission.CALL_PHONE") else emptyList()
    val smsPermissions: List<String> = if (direct) listOf("android.permission.SEND_SMS") else emptyList()
}
