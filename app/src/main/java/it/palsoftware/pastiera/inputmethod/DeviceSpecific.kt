package it.palsoftware.pastiera.inputmethod

import android.os.Build
import android.view.InputDevice
import android.view.KeyEvent
import it.palsoftware.pastiera.DeviceIdentitySnapshot

object DeviceSpecific {
    enum class InputDeviceKind {
        BUILT_IN,
        ACCESSORY,
        UNKNOWN
    }

    data class KeyboardInputIdentity(
        val name: String,
        val descriptor: String,
        val vendorId: Int,
        val productId: Int,
        val sources: Int,
        val keyboardType: Int,
        val isExternal: Boolean,
        val isVirtual: Boolean
    )

    data class ResolvedInputProfile(
        val profileId: String,
        val kind: InputDeviceKind,
        val autoDetected: Boolean
    )

    data class RemappedHardwareEvent(
        val keyCode: Int,
        val event: KeyEvent?
    )

    private enum class KeyboardFamily {
        BLACKBERRY,
        UNIHERTZ,
        MINIMAL,
        UNKNOWN
    }

    private enum class KeyboardModel {
        Q25,
        KEY2,
        TITAN_2_ELITE_QWERTY,
        TITAN_2,
        TITAN_POCKET,
        TITAN_SLIM,
        TITAN_ORIGINAL,
        MINIMAL_PHONE,
        UNKNOWN
    }

    private data class DeviceProfile(
        val family: KeyboardFamily,
        val model: KeyboardModel,
        val physicalLayoutName: String,
        val needsEventRemapping: Boolean
    )

    // Unihertz scan codes (Titan2)
    private const val SCANCODE_TITAN2_CTRL: Int = 251
    private const val SCANCODE_TITAN2_SYM: Int = 253

    private const val KEYCODE_CTRL: Int = KeyEvent.KEYCODE_CTRL_LEFT
    private const val KEYCODE_SYM: Int = KeyEvent.KEYCODE_SYM
    // Zinwa Q25: use right shift as CTRL, right ALT as SYM
    private const val KEYCODE_Q25_CTRL: Int = KeyEvent.KEYCODE_SHIFT_RIGHT
    private const val KEYCODE_Q25_SYM: Int = KeyEvent.KEYCODE_ALT_RIGHT

    // Unihertz Titan Slim with Gargoyle GSI: use NULL/183 as CTRL, MENU as SYM
    private const val KEYCODE_GGSI_CTRL: Int = 0 // scancode 183
    private const val SCANCODE_GGSI_CTRL: Int = 183
    private const val KEYCODE_GGSI_SYM: Int = KeyEvent.KEYCODE_MENU

    private const val RELOADABLE_META_MASK: Int =
        KeyEvent.META_SHIFT_MASK or
            KeyEvent.META_ALT_MASK or
            KeyEvent.META_CTRL_MASK or
            KeyEvent.META_SYM_ON

    private const val META_Q25_SHIFT: Int = KeyEvent.META_SHIFT_LEFT_ON
    private const val META_Q25_ALT: Int = KeyEvent.META_ALT_LEFT_ON
    private const val META_Q25_CTRL: Int = KeyEvent.META_SHIFT_RIGHT_ON
    private const val META_Q25_SYM: Int = KeyEvent.META_ALT_RIGHT_ON
    private const val META_Q25_CTRL_OR_SYM: Int = META_Q25_CTRL or META_Q25_SYM

    private const val META_SHIFT: Int = KeyEvent.META_SHIFT_LEFT_ON or KeyEvent.META_SHIFT_ON
    private const val META_ALT: Int = KeyEvent.META_ALT_LEFT_ON or KeyEvent.META_ALT_ON
    private const val META_CTRL: Int = KeyEvent.META_CTRL_LEFT_ON or KeyEvent.META_CTRL_ON
    private const val META_SYM: Int = KeyEvent.META_SYM_ON

    private var lastQ25MetaState: Int = 0
    private var lastGGSIMetaState: Int = 0

    private var keyboardModelForProfileCached : KeyboardModel? = null
    private fun keyboardModelForProfile() : KeyboardModel {
        if (keyboardModelForProfileCached != null)
            return keyboardModelForProfileCached!!
        keyboardModelForProfileCached = resolveDeviceProfile().model
        return keyboardModelForProfileCached!!
    }

    var deviceNameCached : String? = null
    fun deviceName() : String {
        if (deviceNameCached != null)
            return deviceNameCached!!
        deviceNameCached = Build.BRAND + " " + Build.MODEL
        return deviceNameCached!!
    }

    private var keyboardNameCached : String? = null
    fun keyboardName() : String {
        if (keyboardNameCached != null)
            return keyboardNameCached!!
        keyboardNameCached = when (resolveDeviceProfile().family) {
            KeyboardFamily.BLACKBERRY -> "Blackberry"
            KeyboardFamily.UNIHERTZ -> "Unihertz"
            KeyboardFamily.MINIMAL -> "Minimal"
            KeyboardFamily.UNKNOWN -> "unknown"
        }
        return keyboardNameCached!!
    }

    fun remapHardwareKeyEvent(
        keyCode: Int,
        event: KeyEvent?
    ): RemappedHardwareEvent {
        val model = resolveDeviceProfile().model
        // handle Q25 keys directly
        if (model == KeyboardModel.Q25) {
            if (shouldRemapQ25Event(keyCode, event))
                return remapQ25KeyEvent(keyCode, event)
        }
        else if (needsGGSIEventRemapping) {
            if (shouldRemapGGSIEvent(keyCode, event))
                return remapGGSIKeyEvent(keyCode, event)
        }
        // Key2 keyboards: normalize
        else if (model == KeyboardModel.KEY2) {
            val canonicalKeyCode = PhysicalKeyPositionNormalizer
                .canonicalAlphabeticKeyCode(event?.scanCode ?: -1)
                ?: keyCode
            if (shouldRemapK2Event(keyCode, event, canonicalKeyCode))
                return remapK2KeyEvent(canonicalKeyCode, event!!)
        }
        return RemappedHardwareEvent(keyCode, event)
    }

    // Q25 stuff

    private fun shouldRemapQ25Event(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KEYCODE_Q25_SYM || keyCode == KEYCODE_Q25_CTRL)
            return true
        if (event == null)
            return false
        val combinedMetaState = event.metaState or lastQ25MetaState
        return (combinedMetaState and META_Q25_CTRL_OR_SYM) != 0
    }

    private fun shouldRemapGGSIEvent(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KEYCODE_GGSI_SYM)
            return true
        if (keyCode == KEYCODE_GGSI_CTRL && event?.scanCode == SCANCODE_GGSI_CTRL)
            return true
        return (lastGGSIMetaState and (META_SYM or META_CTRL)) != 0
    }

    private fun remapQ25KeyEvent(keyCode: Int, event: KeyEvent?): RemappedHardwareEvent {
        val normalizedKeyCode = when (keyCode) {
            KEYCODE_Q25_CTRL -> KEYCODE_CTRL
            KEYCODE_Q25_SYM -> KEYCODE_SYM
            else -> keyCode
        }
        return RemappedHardwareEvent(normalizedKeyCode, patchQ25MetaState(event))
    }

    private fun remapGGSIKeyEvent(keyCode: Int, event: KeyEvent?): RemappedHardwareEvent {
        val normalizedKeyCode = when (keyCode) {
            KEYCODE_GGSI_CTRL -> if (event?.scanCode == SCANCODE_GGSI_CTRL) KEYCODE_CTRL else keyCode
            KEYCODE_GGSI_SYM -> KEYCODE_SYM
            else -> keyCode
        }
        return RemappedHardwareEvent(normalizedKeyCode, patchGGSIMetaState(event))
    }

    private fun patchQ25MetaState(event: KeyEvent?): KeyEvent? {
        if (event == null)
            return null
        val currentMetaState = event.metaState
        val combinedMetaState = currentMetaState or lastQ25MetaState
        lastQ25MetaState = currentMetaState
        if (((combinedMetaState and META_Q25_CTRL_OR_SYM) == 0) and
            (event.keyCode != KEYCODE_Q25_SYM) and (event.keyCode != KEYCODE_Q25_CTRL))
        {
            return event
        }
        val normalizedMetaState = rebuildQ25NormalizedMetaState(currentMetaState)
        lastQ25MetaState = normalizedMetaState
        val normalizedKeyCode = when (event.keyCode) {
            KEYCODE_Q25_CTRL -> KEYCODE_CTRL
            KEYCODE_Q25_SYM -> KEYCODE_SYM
            else -> event.keyCode
        }
        val normalizedScanCode = when (event.keyCode) {
            KEYCODE_Q25_CTRL -> SCANCODE_TITAN2_CTRL
            KEYCODE_Q25_SYM -> SCANCODE_TITAN2_SYM
            else -> event.scanCode
        }
        if (normalizedMetaState == currentMetaState &&
            normalizedKeyCode == event.keyCode &&
            normalizedScanCode == event.scanCode)
        {
            return event
        }
        return KeyEvent(
            event.downTime,
            event.eventTime,
            event.action,
            normalizedKeyCode,
            event.repeatCount,
            normalizedMetaState,
            event.deviceId,
            normalizedScanCode,
            event.flags,
            event.source
        )
    }

    private fun patchGGSIMetaState(event: KeyEvent?): KeyEvent? {
        if (event == null)
            return null
        if ((event.keyCode != KEYCODE_GGSI_SYM) and
            ((event.keyCode != KEYCODE_GGSI_CTRL) or (event.scanCode != SCANCODE_GGSI_CTRL))) {
            return event
        }
        val normalizedKeyCode = when (event.keyCode) {
            KEYCODE_GGSI_CTRL -> if (event.scanCode == SCANCODE_GGSI_CTRL) KEYCODE_CTRL else event.keyCode
            KEYCODE_GGSI_SYM -> KEYCODE_SYM
            else -> event.keyCode
        }
        val normalizedScanCode = when (event.keyCode) {
            KEYCODE_GGSI_CTRL -> if (event.scanCode == SCANCODE_GGSI_CTRL) SCANCODE_TITAN2_CTRL else event.scanCode
            KEYCODE_GGSI_SYM -> SCANCODE_TITAN2_SYM
            else -> event.scanCode
        }
        if (normalizedKeyCode == KEYCODE_CTRL) {
            if (event.action == KeyEvent.ACTION_UP)
                lastGGSIMetaState = lastGGSIMetaState and META_CTRL.inv()
            else if (event.action == KeyEvent.ACTION_DOWN)
                lastGGSIMetaState = lastGGSIMetaState or META_CTRL
        }
        else if (normalizedKeyCode == KEYCODE_SYM) {
            if (event.action == KeyEvent.ACTION_UP)
                lastGGSIMetaState = lastGGSIMetaState and META_SYM.inv()
            else if (event.action == KeyEvent.ACTION_DOWN)
                lastGGSIMetaState = lastGGSIMetaState or META_SYM
        }
        val normalizedMetaState = event.metaState and (META_CTRL or META_SYM).inv() or lastGGSIMetaState
        if (normalizedKeyCode == event.keyCode &&
            normalizedScanCode == event.scanCode &&
            normalizedMetaState == event.metaState)
        {
            return event
        }
        return KeyEvent(
            event.downTime,
            event.eventTime,
            event.action,
            normalizedKeyCode,
            event.repeatCount,
            normalizedMetaState,
            event.deviceId,
            normalizedScanCode,
            event.flags,
            event.source
        )
    }

    private fun rebuildQ25NormalizedMetaState(metaState: Int): Int {
        val mappedShift = if ((metaState and META_Q25_SHIFT) != 0) META_SHIFT else 0
        val mappedCtrl = if ((metaState and META_Q25_CTRL) != 0) META_CTRL else 0
        val mappedAlt = if ((metaState and META_Q25_ALT) != 0) META_ALT else 0
        val mappedSym = if ((metaState and META_Q25_SYM) != 0) META_SYM else 0
        val mappedMetaState = mappedShift or mappedCtrl or mappedAlt or mappedSym
        return (metaState and RELOADABLE_META_MASK.inv()) or mappedMetaState
    }

    // Key2 stuff

    private fun shouldRemapK2Event(keyCode: Int, event: KeyEvent?, normalizedKeyCode: Int): Boolean {
        return (keyCode != normalizedKeyCode) and (event != null)
    }

    private fun remapK2KeyEvent(keyCode: Int, event: KeyEvent): RemappedHardwareEvent {
        return RemappedHardwareEvent(
            keyCode = keyCode,
            event = KeyEvent(
                event.downTime,
                event.eventTime,
                event.action,
                keyCode,
                event.repeatCount,
                event.metaState,
                event.deviceId,
                event.scanCode,
                event.flags,
                event.source
            )
        )
    }

    private data class BuildFingerprint(
        val brand: String,
        val manufacturer: String,
        val model: String,
        val device: String,
        val product: String,
        val board: String,
        val display: String,
        val fingerprint: String
    ) {
        fun containsAny(vararg tokens: String): Boolean {
            return tokens.any { token ->
                brand.contains(token) ||
                    manufacturer.contains(token) ||
                    model.contains(token) ||
                    device.contains(token) ||
                    product.contains(token) ||
                    board.contains(token) ||
                    display.contains(token)
            }
        }
    }

    private var fingerprintCached : BuildFingerprint? = null
    private fun buildFingerprint() : BuildFingerprint {
        if (fingerprintCached != null)
            return fingerprintCached!!
        fingerprintCached = BuildFingerprint(
            brand = Build.BRAND.orEmpty().lowercase(),
            manufacturer = Build.MANUFACTURER.orEmpty().lowercase(),
            model = Build.MODEL.orEmpty().lowercase(),
            device = Build.DEVICE.orEmpty().lowercase(),
            product = Build.PRODUCT.orEmpty().lowercase(),
            board = Build.BOARD.orEmpty().lowercase(),
            display = Build.DISPLAY.orEmpty().lowercase(),
            fingerprint = Build.FINGERPRINT.orEmpty()
        )
        return fingerprintCached!!
    }

    private var currentDeviceProfileCached: DeviceProfile? = null
    private var needsGGSIEventRemapping: Boolean = false

    private fun resolveDeviceProfile(): DeviceProfile {
        if (currentDeviceProfileCached != null)
            return currentDeviceProfileCached!!
        val fp = buildFingerprint()
        if (isQ25(fp))
            currentDeviceProfileCached = DeviceProfile(
                family = KeyboardFamily.BLACKBERRY,
                model = KeyboardModel.Q25,
                physicalLayoutName = "Q25",
                needsEventRemapping = true
            )
        else if (isKey2(fp))
            currentDeviceProfileCached = DeviceProfile(
                family = KeyboardFamily.BLACKBERRY,
                model = KeyboardModel.KEY2,
                physicalLayoutName = "key2",
                needsEventRemapping = false
            )
        else if (isTitan2EliteQwerty(fp)) {
            currentDeviceProfileCached = DeviceProfile(
                family = KeyboardFamily.UNIHERTZ,
                model = KeyboardModel.TITAN_2_ELITE_QWERTY,
                physicalLayoutName = "titan2elite_qwerty",
                needsEventRemapping = false
            )
        }
        else if (isTitanFamily(fp)) {
            val model = resolveTitanModel(fp)
            currentDeviceProfileCached = DeviceProfile(
                family = KeyboardFamily.UNIHERTZ,
                model = model,
                physicalLayoutName = when (model) {
                    KeyboardModel.TITAN_ORIGINAL -> "titan"
                    else -> "titan2"
                },
                needsEventRemapping = isGargoyleROM(fp)
            )
            needsGGSIEventRemapping = isGargoyleROM(fp)
        }
        else if (isMinimalPhone(fp))
            currentDeviceProfileCached = DeviceProfile(
                family = KeyboardFamily.MINIMAL,
                model = KeyboardModel.MINIMAL_PHONE,
                physicalLayoutName = "mp01",
                needsEventRemapping = false
            )
        else
            currentDeviceProfileCached = DeviceProfile(
                family = KeyboardFamily.UNKNOWN,
                model = KeyboardModel.UNKNOWN,
                physicalLayoutName = "unknown",
                needsEventRemapping = false
            )
        return currentDeviceProfileCached!!
    }

    fun detectedInputProfiles(): List<ResolvedInputProfile> {
        val profiles = mutableListOf<ResolvedInputProfile>()
        val builtIn = resolveDeviceProfile()
        if (builtIn.model != KeyboardModel.UNKNOWN) {
            profiles += ResolvedInputProfile(
                profileId = builtIn.physicalLayoutName,
                kind = InputDeviceKind.BUILT_IN,
                autoDetected = true
            )
        }
        InputDevice.getDeviceIds().forEach { deviceId ->
            val device = InputDevice.getDevice(deviceId) ?: return@forEach
            val identity = keyboardInputIdentity(device)
        }
        return profiles.distinctBy { it.kind to it.profileId }
    }

    private fun keyboardInputIdentity(device: InputDevice): KeyboardInputIdentity {
        return KeyboardInputIdentity(
            name = device.name.orEmpty(),
            descriptor = device.descriptor.orEmpty(),
            vendorId = device.vendorId,
            productId = device.productId,
            sources = device.sources,
            keyboardType = device.keyboardType,
            isExternal = device.isExternal,
            isVirtual = device.isVirtual
        )
    }

    internal fun setBuildFingerprintForTests(
        brand: String,
        manufacturer: String,
        model: String,
        device: String,
        product: String,
        board: String = "",
        display: String = "",
        fingerprint: String = ""
    ) {
    }

    internal fun clearTestOverrides() {
    }

    private fun isQ25(fp: BuildFingerprint): Boolean {
        return fp.containsAny("q25") &&
            (fp.containsAny("zinwa", "blackberry", "q20") || fp.device == "q25" || fp.model == "q25")
    }

    private fun isKey2(fp: BuildFingerprint): Boolean {
        // LineageOS Key2 codenames:
        // - KEY2: athena
        // - KEY2 LE: luna
        if (fp.device == "athena" || fp.device == "luna") {
            return true
        }
        return fp.containsAny("blackberry key2", "key2", "bbf100")
    }

    private fun isMinimalPhone(fp: BuildFingerprint): Boolean {
        return fp.containsAny("minimal_phone") || (fp.containsAny("mp01") && fp.containsAny("along"))
    }

    private fun isTitanFamily(fp: BuildFingerprint): Boolean {
        return fp.containsAny("unihertz", "titan")
    }

    private fun isGargoyleROM(fp: BuildFingerprint): Boolean {
        return fp.containsAny("gargoyle")
    }

    private fun isTitan2EliteQwerty(fp: BuildFingerprint): Boolean {
        val strictTokenMatch = fp.containsAny(
            "titan2elite_qwerty",
            "titan2elite-qwerty",
            "titan2eliteqwerty"
        )
        if (strictTokenMatch) {
            return true
        }

        // Reviewer devices may expose Titan 2-like model/product, but still leak Elite traits
        // via BOARD or DISPLAY. Use these only inside the Unihertz Titan family.
        val looksLikeTitanFamily = fp.containsAny("unihertz", "titan")
        val hasEliteDisplay = fp.display.contains("elite")
        val hasEliteBoard = fp.board.contains("g72")
        return looksLikeTitanFamily && (hasEliteDisplay || hasEliteBoard)
    }

    private fun resolveTitanModel(fp: BuildFingerprint): KeyboardModel {
        return when {
            fp.containsAny("titan pocket", "titan_pocket") -> KeyboardModel.TITAN_POCKET
            fp.containsAny("titan slim", "titan_slim") -> KeyboardModel.TITAN_SLIM
            fp.containsAny("titan 2", "titan2") -> KeyboardModel.TITAN_2
            fp.containsAny("titan") -> KeyboardModel.TITAN_ORIGINAL
            else -> KeyboardModel.UNKNOWN
        }
    }

    private var detectedDeviceIdentityCached : DeviceIdentitySnapshot? = null
    fun detectedDeviceIdentity(): DeviceIdentitySnapshot {
        if (detectedDeviceIdentityCached != null)
            return detectedDeviceIdentityCached!!
        val fingerprint = buildFingerprint()
        val model = resolveDeviceProfile().model
        val fallbackName = listOf(fingerprint.brand, fingerprint.model)
            .filter(String::isNotBlank)
            .joinToString(" ")
            .ifBlank { "Unknown device" }
        detectedDeviceIdentityCached =  DeviceIdentitySnapshot(
            stableId = when (model) {
                KeyboardModel.Q25 -> "q25"
                KeyboardModel.KEY2 -> "key2"
                KeyboardModel.TITAN_2_ELITE_QWERTY -> "titan2-elite"
                KeyboardModel.TITAN_2 -> "titan2"
                KeyboardModel.TITAN_POCKET -> "titan-pocket"
                KeyboardModel.TITAN_SLIM -> "titan-slim"
                KeyboardModel.TITAN_ORIGINAL -> "titan"
                KeyboardModel.MINIMAL_PHONE -> "minimal-phone"
                KeyboardModel.UNKNOWN -> null
            },
            displayName = when (model) {
                KeyboardModel.Q25 -> "Q25"
                KeyboardModel.KEY2 -> "BlackBerry KEY2"
                KeyboardModel.TITAN_2_ELITE_QWERTY -> "Titan 2 Elite"
                KeyboardModel.TITAN_2 -> "Titan 2"
                KeyboardModel.TITAN_POCKET -> "Titan Pocket"
                KeyboardModel.TITAN_SLIM -> "Titan Slim"
                KeyboardModel.TITAN_ORIGINAL -> "Titan"
                KeyboardModel.MINIMAL_PHONE -> "Minimal Phone"
                KeyboardModel.UNKNOWN -> fallbackName
            },
            brand = fingerprint.brand,
            manufacturer = fingerprint.manufacturer,
            model = fingerprint.model,
            device = fingerprint.device,
            product = fingerprint.product,
            board = fingerprint.board,
            buildDisplay = fingerprint.display,
            buildFingerprint = fingerprint.fingerprint
        )
        return detectedDeviceIdentityCached!!
    }

    private var physicalKeyboardNameCached : String? = null
    private var hasBlackberryKeyboardCached : Boolean? = null
    private var hasUnihertzKeyboardCached : Boolean? = null
    private var isTitan2DeviceCached : Boolean? = null
    private var isTitan2EliteDeviceCached : Boolean? = null
    private var isMinimalPhoneDeviceCached : Boolean? = null
    private var needsEventRemappingCached : Boolean? = null

    fun physicalKeyboardName() : String {
        if (physicalKeyboardNameCached == null)
            physicalKeyboardNameCached = resolveDeviceProfile().physicalLayoutName
        return physicalKeyboardNameCached!!
    }

    fun hasBlackberryKeyboard() : Boolean {
        if (hasBlackberryKeyboardCached == null)
            hasBlackberryKeyboardCached = resolveDeviceProfile().family == KeyboardFamily.BLACKBERRY
        return hasBlackberryKeyboardCached!!
    }

    fun hasUnihertzKeyboard() : Boolean {
        if (hasUnihertzKeyboardCached == null)
            hasUnihertzKeyboardCached = resolveDeviceProfile().family == KeyboardFamily.UNIHERTZ
        return hasUnihertzKeyboardCached!!
    }

    fun isTitan2Device() : Boolean {
        if (isTitan2DeviceCached == null) {
            val device = resolveDeviceProfile()
            isTitan2DeviceCached =
                (device.model == KeyboardModel.TITAN_2) or
                        (device.model == KeyboardModel.TITAN_2_ELITE_QWERTY)
        }
        return isTitan2DeviceCached!!
    }

    fun isTitan2EliteDevice() : Boolean {
        if (isTitan2EliteDeviceCached == null)
            isTitan2EliteDeviceCached = resolveDeviceProfile().model == KeyboardModel.TITAN_2_ELITE_QWERTY
        return isTitan2EliteDeviceCached!!
    }

    fun isMinimalPhoneDevice() : Boolean {
        if (isMinimalPhoneDeviceCached == null)
            isMinimalPhoneDeviceCached = resolveDeviceProfile().model == KeyboardModel.MINIMAL_PHONE
        return isMinimalPhoneDeviceCached!!
    }

    fun needsEventRemapping() : Boolean {
        if (needsEventRemappingCached == null)
            needsEventRemappingCached = resolveDeviceProfile().needsEventRemapping
        return needsEventRemappingCached!!
    }

}
