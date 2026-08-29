package com.example.bridge

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.ContactsContract
import android.provider.Settings
import androidx.core.content.ContextCompat
import java.util.Locale

data class ContactMatch(
    val id: String,
    val name: String,
    val phoneNumber: String
)

data class ActionResult(
    val success: Boolean,
    val actionType: String,
    val message: String,
    val details: String? = null,
    val contacts: List<ContactMatch>? = null
)

object AppActionBridge {

    fun openWhatsApp(context: Context): ActionResult {
        val packageManager = context.packageManager
        val packagesToTry = listOf("com.whatsapp", "com.whatsapp.w4b")
        
        for (pkg in packagesToTry) {
            val launchIntent = packageManager.getLaunchIntentForPackage(pkg)
            if (launchIntent != null) {
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                return try {
                    context.startActivity(launchIntent)
                    ActionResult(
                        success = true,
                        actionType = "openWhatsApp",
                        message = "WhatsApp opened successfully.",
                        details = "Package: $pkg"
                    )
                } catch (e: Exception) {
                    ActionResult(
                        success = false,
                        actionType = "openWhatsApp",
                        message = "Failed to launch WhatsApp: ${e.localizedMessage}"
                    )
                }
            }
        }

        // Try deep link fallback
        try {
            val deepLinkIntent = Intent(Intent.ACTION_VIEW).apply {
                data = Uri.parse("whatsapp://send")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (deepLinkIntent.resolveActivity(packageManager) != null) {
                context.startActivity(deepLinkIntent)
                return ActionResult(
                    success = true,
                    actionType = "openWhatsApp",
                    message = "WhatsApp opened via deep link."
                )
            }
        } catch (_: Exception) {}

        // Browser fallback / Web link
        try {
            val webIntent = Intent(Intent.ACTION_VIEW).apply {
                data = Uri.parse("https://web.whatsapp.com")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (webIntent.resolveActivity(packageManager) != null) {
                context.startActivity(webIntent)
                return ActionResult(
                    success = true,
                    actionType = "openWhatsApp",
                    message = "WhatsApp is not installed. Opened WhatsApp Web in browser."
                )
            }
        } catch (_: Exception) {}

        return ActionResult(
            success = false,
            actionType = "openWhatsApp",
            message = "WhatsApp is not installed on this device."
        )
    }

    fun openApp(context: Context, appName: String): ActionResult {
        val cleanName = appName.trim().lowercase(Locale.getDefault())
        val pm = context.packageManager

        // Known common mappings
        val commonPackageMap = mapOf(
            "whatsapp" to "com.whatsapp",
            "youtube" to "com.google.android.youtube",
            "yt" to "com.google.android.youtube",
            "instagram" to "com.instagram.android",
            "insta" to "com.instagram.android",
            "chrome" to "com.android.chrome",
            "google chrome" to "com.android.chrome",
            "maps" to "com.google.android.apps.maps",
            "google maps" to "com.google.android.apps.maps",
            "camera" to "camera",
            "settings" to "settings",
            "setting" to "settings",
            "spotify" to "com.spotify.music",
            "gmail" to "com.google.android.gm",
            "photos" to "com.google.android.apps.photos",
            "playstore" to "com.android.vending",
            "play store" to "com.android.vending",
            "clock" to "com.google.android.deskclock",
            "calculator" to "com.google.android.calculator"
        )

        // Special system shortcuts
        if (cleanName == "settings" || cleanName == "device settings" || cleanName == "phone settings") {
            return try {
                val intent = Intent(Settings.ACTION_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                ActionResult(true, "openApp", "Settings opened successfully.", details = "System Settings")
            } catch (e: Exception) {
                ActionResult(false, "openApp", "Could not open settings: ${e.localizedMessage}")
            }
        }

        if (cleanName == "camera") {
            return try {
                val intent = Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                ActionResult(true, "openApp", "Camera opened successfully.")
            } catch (_: Exception) {
                ActionResult(false, "openApp", "Could not open camera app.")
            }
        }

        // Direct common package match
        val mappedPackage = commonPackageMap[cleanName]
        if (mappedPackage != null && mappedPackage != "settings" && mappedPackage != "camera") {
            val launchIntent = pm.getLaunchIntentForPackage(mappedPackage)
            if (launchIntent != null) {
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                return try {
                    context.startActivity(launchIntent)
                    ActionResult(true, "openApp", "Opened $appName.", details = mappedPackage)
                } catch (e: Exception) {
                    ActionResult(false, "openApp", "Failed to launch $appName: ${e.localizedMessage}")
                }
            }
        }

        // Search installed apps by name
        try {
            val installedApps = pm.getInstalledApplications(PackageManager.GET_META_DATA)
            for (appInfo in installedApps) {
                val appLabel = pm.getApplicationLabel(appInfo).toString().lowercase(Locale.getDefault())
                if (appLabel == cleanName || appLabel.contains(cleanName) || cleanName.contains(appLabel)) {
                    val launchIntent = pm.getLaunchIntentForPackage(appInfo.packageName)
                    if (launchIntent != null) {
                        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(launchIntent)
                        val actualLabel = pm.getApplicationLabel(appInfo).toString()
                        return ActionResult(
                            success = true,
                            actionType = "openApp",
                            message = "Opened $actualLabel.",
                            details = appInfo.packageName
                        )
                    }
                }
            }
        } catch (_: Exception) {}

        // Fallback for web search or store
        return ActionResult(
            success = false,
            actionType = "openApp",
            message = "App '$appName' is not installed on this device."
        )
    }

    fun openUrl(context: Context, rawUrl: String): ActionResult {
        val targetUrl = if (!rawUrl.startsWith("http://") && !rawUrl.startsWith("https://")) {
            "https://$rawUrl"
        } else {
            rawUrl
        }

        return try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            ActionResult(
                success = true,
                actionType = "openUrl",
                message = "Opened $targetUrl",
                details = targetUrl
            )
        } catch (e: Exception) {
            ActionResult(
                success = false,
                actionType = "openUrl",
                message = "Could not open URL: ${e.localizedMessage}"
            )
        }
    }

    fun makeCall(context: Context, phoneNumber: String): ActionResult {
        val cleanedNumber = phoneNumber.replace(Regex("[^0-9+]"), "")
        if (cleanedNumber.isEmpty()) {
            return ActionResult(
                success = false,
                actionType = "makeCall",
                message = "Invalid phone number provided."
            )
        }

        val hasCallPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CALL_PHONE
        ) == PackageManager.PERMISSION_GRANTED

        return try {
            val intent = if (hasCallPermission) {
                Intent(Intent.ACTION_CALL, Uri.parse("tel:$cleanedNumber")).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            } else {
                Intent(Intent.ACTION_DIAL, Uri.parse("tel:$cleanedNumber")).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            context.startActivity(intent)
            val actionDesc = if (hasCallPermission) "Calling" else "Opening dialer for"
            ActionResult(
                success = true,
                actionType = "makeCall",
                message = "$actionDesc $cleanedNumber",
                details = cleanedNumber
            )
        } catch (e: Exception) {
            ActionResult(
                success = false,
                actionType = "makeCall",
                message = "Failed to initiate call: ${e.localizedMessage}"
            )
        }
    }

    fun searchContacts(context: Context, contactQuery: String): List<ContactMatch> {
        val matches = mutableListOf<ContactMatch>()
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return matches
        }

        val queryNormalized = contactQuery.trim().lowercase(Locale.getDefault())

        // Map common Indian family nicknames
        val searchTerms = mutableSetOf(queryNormalized)
        when (queryNormalized) {
            "mom", "mummy", "maa", "mother", "amma", "aai" -> {
                searchTerms.addAll(listOf("mom", "mummy", "maa", "mother", "amma", "aai", "mataji"))
            }
            "dad", "papa", "father", "daddy", "appa", "baba" -> {
                searchTerms.addAll(listOf("dad", "papa", "father", "daddy", "appa", "baba", "pitaji"))
            }
            "bro", "brother", "bhai", "bhaiya" -> {
                searchTerms.addAll(listOf("bro", "brother", "bhai", "bhaiya"))
            }
            "sis", "sister", "didi", "behan" -> {
                searchTerms.addAll(listOf("sis", "sister", "didi", "behan"))
            }
        }

        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )

        try {
            val cursor = context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                null,
                null,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
            )

            cursor?.use {
                val idIndex = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
                val nameIndex = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val numberIndex = it.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)

                val seenNumbers = mutableSetOf<String>()

                while (it.moveToNext()) {
                    val id = if (idIndex >= 0) it.getString(idIndex) else ""
                    val name = if (nameIndex >= 0) it.getString(nameIndex) ?: "" else ""
                    val rawNumber = if (numberIndex >= 0) it.getString(numberIndex) ?: "" else ""
                    val cleanedNumber = rawNumber.replace(" ", "").replace("-", "")

                    if (cleanedNumber.isNotEmpty() && !seenNumbers.contains(cleanedNumber)) {
                        val nameLower = name.lowercase(Locale.getDefault())
                        val isMatch = searchTerms.any { term ->
                            nameLower == term || nameLower.contains(term) || term.contains(nameLower)
                        }

                        if (isMatch) {
                            seenNumbers.add(cleanedNumber)
                            matches.add(ContactMatch(id, name, rawNumber))
                        }
                    }
                }
            }
        } catch (_: Exception) {}

        return matches
    }

    fun callContact(context: Context, contactQuery: String): ActionResult {
        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasPermission) {
            return ActionResult(
                success = false,
                actionType = "callContact",
                message = "Contacts permission is needed to find '${contactQuery}'. Please allow access."
            )
        }

        val matches = searchContacts(context, contactQuery)

        return when {
            matches.isEmpty() -> {
                ActionResult(
                    success = false,
                    actionType = "callContact",
                    message = "No contact found matching '$contactQuery' on this device."
                )
            }
            matches.size == 1 -> {
                val contact = matches[0]
                val callResult = makeCall(context, contact.phoneNumber)
                ActionResult(
                    success = callResult.success,
                    actionType = "callContact",
                    message = if (callResult.success) "Calling ${contact.name} (${contact.phoneNumber})..." else callResult.message,
                    details = "${contact.name}: ${contact.phoneNumber}",
                    contacts = matches
                )
            }
            else -> {
                ActionResult(
                    success = true,
                    actionType = "callContactDisambiguation",
                    message = "Found ${matches.size} contacts matching '$contactQuery'. Which one would you like to call?",
                    details = matches.joinToString(", ") { "${it.name} (${it.phoneNumber})" },
                    contacts = matches
                )
            }
        }
    }
}
