package io.github.samolego.canta.ops

import io.github.samolego.canta.CanaPackage
import io.github.samolego.canta.data.proto.OperationRecord
import org.json.JSONObject

/**
 * [removes] is true when undoing takes an app away again; only then does the undo need the safety check and its
 * list. [RestoreScript.plan] sets it from what the commands do to the app, not only from their verbs:
 * `pm default-state` disables an app whose manifest disables it, and is counted as removing unless the record
 * shows the app was enabled before.
 *
 * [owner], when set, is the app a numeric UID in the commands belongs to: the restore script runs them only
 * while that package still has that UID in that user, because Android gives a freed UID to the next app.
 */
data class RestorePlan(
    val commands: List<List<String>>,
    val notes: List<String> = emptyList(),
    val removes: Boolean = commands.any { it.getOrNull(1) in REMOVING_VERBS },
    val owner: AppUid? = null,
    /** Lines the script shows as comments: nothing to run and nothing for the user to do. */
    val remarks: List<String> = emptyList(),
) {
    data class AppUid(val packageName: String, val userId: Int, val uid: Int)


    companion object {
        val REMOVING_VERBS = setOf("disable", "disable-user", "disable-until-used", "uninstall", "suspend")
    }
}

object RestoreScript {
    fun quote(value: String): String = "'" + value.replace("'", "'\"'\"'") + "'"

    fun plan(record: OperationRecord): RestorePlan = try {
        require(record.userId >= 0)
        val before = SnapshotState.read(record.previousState)
        val after = runCatching { SnapshotState.read(record.afterState) }.getOrDefault(JSONObject())
        val user = record.userId.toString()
        val pkg = record.packageName
        val commands = mutableListOf<List<String>>()
        val notes = mutableListOf<String>()
        var owner: RestorePlan.AppUid? = null
        val remarks = mutableListOf<String>()
        fun command(vararg args: String) { commands += args.toList() }
        fun uid(): Int {
            val appId = before.getInt("appId")
            require(appId in 10_000 until 100_000) { "Invalid app UID" }
            return (record.userId.toLong() * 100_000 + appId).also { require(it <= Int.MAX_VALUE) }.toInt()
                .also { owner = RestorePlan.AppUid(pkg, record.userId, it) }
        }
        var disables = false
        fun enabled(target: String) {
            val verb = when (before.getInt("enabledSetting")) {
                0 -> "default-state"; 1 -> "enable"; 2 -> "disable"; 3 -> "disable-user"; 4 -> "disable-until-used"
                else -> error("Unknown enabled state")
            }
            // The default state is whatever the manifest says, so it disables the app unless the record shows
            // that the app was enabled in it.
            if (verb == "default-state") disables = disables || !(before.has("enabled") && before.getBoolean("enabled"))
            command("pm", verb, "--user", user, target)
        }
        when (record.action) {
            "uninstall", "uninstall_keep_data" -> {
                if (before.getBoolean("installed")) {
                    command("cmd", "package", "install-existing", "--user", user, pkg)
                    if (before.has("enabledSetting")) enabled(pkg)
                    if (!before.optBoolean("systemApp", true) && !after.optBoolean("apkAvailable", true))
                        notes += "Android removed the last APK copy of $pkg. Reinstall its APK to recover the app."
                    if (record.action == "uninstall")
                        notes += "Uninstall may have deleted data for $pkg. Installation can be restored; deleted app data cannot be recovered."
                }
            }
            "reinstall" -> if (!before.getBoolean("installed")) command("pm", "uninstall", "-k", "--user", user, pkg)
            "remove_updates" -> if (!before.getBoolean("installed") && after.optBoolean("installed")) {
                command("pm", "uninstall", "-k", "--user", user, pkg)
            }
            "disable", "enable" -> enabled(pkg)
            "component" -> enabled(before.getString("component"))
            "suspend" -> command("pm", if (before.getBoolean("suspended")) "suspend" else "unsuspend", "--user", user, pkg)
            // Cana no longer suspends apps, so an app it unsuspended stays that way.
            "unsuspend" -> remarks += "$pkg was unsuspended and is left that way."
            "background" -> {
                command("cmd", "appops", "set", "--user", user, pkg, "RUN_ANY_IN_BACKGROUND", before.getString("runAnyInBackground"))
                if (before.getInt("standbyBucket") != 5)
                    command("am", "set-standby-bucket", "--user", user, pkg, before.getInt("standbyBucket").toString())
            }
            // Privacy controls were removed from Cana; their old records are restored with plain shell commands.
            "metered", "metered_reapply" -> {
                val policy = before.getInt("meteredPolicy")
                require(policy in setOf(0, 1, 4, 5)) { "Unknown metered data policy" }
                command("cana_metered", uid().toString(), policy.toString())
            }
            // Saved restrictions are no longer reapplied, so there is nothing to put back for these.
            "metered_desired_restore", "network_desired_restore", "network_forget", "metered_forget" -> Unit
            "network", "network_reapply" -> {
                if (before.has("networkRule")) {
                    uid()
                    val rule = before.getInt("networkRule")
                    require(rule in 0..2)
                    when {
                        record.userId == 0 -> command("cmd", "connectivity", "set-package-networking-enabled", (rule != 2).toString(), pkg)
                        rule == 2 -> notes += "The network block for $pkg in user ${record.userId} cannot be reapplied."
                        else -> notes += "Restart the device to lift the network block on $pkg in user ${record.userId}."
                    }
                } else {
                    require(record.userId == 0) { "Legacy networking records are only safe in the system user" }
                    if (before.has("appId")) uid()
                    command("cmd", "connectivity", "set-package-networking-enabled", before.getBoolean("networkEnabled").toString(), pkg)
                }
            }
            "permissions" -> {
                val permissions = before.getJSONArray("permissions")
                for (index in 0 until permissions.length()) {
                    val permission = permissions.getJSONObject(index)
                    val name = permission.getString("name")
                    val flags = permission.getInt("flags")
                    if (flags and (4 or 16) != 0) continue // system- or policy-fixed
                    command("pm", "clear-permission-flags", "--user", user, pkg, name, "user-fixed", "user-set")
                    command("pm", if (permission.getBoolean("granted")) "grant" else "revoke", "--user", user, pkg, name)
                    val originalFlags = buildList { if (flags and 1 != 0) add("user-set"); if (flags and 2 != 0) add("user-fixed") }
                    if (originalFlags.isNotEmpty()) commands += listOf("pm", "set-permission-flags", "--user", user, pkg, name) + originalFlags
                }
            }
            "system" -> {
                before.optJSONObject("settings")?.let { settings ->
                    for (key in settings.keys()) {
                        require(key in setOf("private_dns_mode", "private_dns_specifier", "captive_portal_mode", "captive_portal_http_url",
                            "captive_portal_https_url", "captive_portal_fallback_url", "captive_portal_other_fallback_urls", "captive_portal_use_https",
                            "wifi_scan_always_enabled", "ble_scan_always_enabled", "mobile_data_always_on"))
                        if (settings.isNull(key)) command("settings", "delete", "global", key)
                        else command("settings", "put", "global", key, settings.getString(key))
                    }
                }
                if (before.has("dataSaver")) command("cmd", "netpolicy", "set", "restrict-background", before.getBoolean("dataSaver").toString())
                require(commands.isNotEmpty()) { "Missing previous system state" }
            }
            // Cana no longer requests WRITE_SECURE_SETTINGS: the grant has no effect and pm would refuse to change it.
            "self_grant_secure_settings" -> Unit
            "self_grant_usage_stats" -> {
                command("cmd", "appops", "set", "--user", user, pkg, "GET_USAGE_STATS", before.getString("appOpMode"))
            }
            else -> error("Unknown history action ${record.action}")
        }
        if (before.optBoolean("updatedSystemApp") && !after.optBoolean("updatedSystemApp", true)) {
            notes += "Removed update APK files for $pkg cannot be restored automatically. Reinstall the previous update APK if needed."
        }
        val essential = SafetyPolicy.protectedPackages(CanaPackage.name)
        val removes = disables || commands.any { it.firstOrNull() == "pm" && it.getOrNull(1) in RestorePlan.REMOVING_VERBS }
        if (pkg in essential && removes) {
            RestorePlan(emptyList(), notes + "Refused a destructive recovery action on essential package $pkg.")
        } else RestorePlan(commands, notes, removes, owner, remarks)
    } catch (e: Exception) {
        RestorePlan(emptyList(), listOf("Cannot safely reconstruct ${record.action} for ${record.packageName}: ${e.message}"))
    }

    fun generate(records: List<OperationRecord>): String {
        val steps = records.asReversed().filter { it.changed || !it.completed }.map { record ->
            val plan = plan(record)
            val removals = plan.commands.filter { it.take(2) == listOf("pm", "uninstall") }
            record to plan.copy(commands = plan.commands - removals.toSet(), notes = plan.notes +
                if (removals.isEmpty()) emptyList() else listOf(
                    "Undo the installation of ${record.packageName} in Cana (user ${record.userId}). " +
                        "A standalone uninstall cannot check whether Android would also remove it from another profile."))
        }
        val manual = steps.sumOf { it.second.notes.size }
        return buildString {
            append("#!/system/bin/sh\n# Cana recovery: run with adb shell sh /data/local/tmp/cana-restore.sh\n")
            append("# Restores captured values in reverse history order. Review manual steps below.\n")
            append("failures=0\nmanual_steps=$manual\n")
            append("run() {\n  \"\$@\"\n  result=\$?\n  if [ \"\$result\" -ne 0 ]; then\n    failures=\$((failures + 1))\n    printf '%s\\n' \"Recovery command failed (\$result): \$*\" >&2\n  fi\n}\n")
            if (steps.any { it.second.commands.any { command -> command.firstOrNull() == "cana_metered" } }) append(METERED)
            if (steps.any { it.second.owner != null && it.second.commands.isNotEmpty() }) append(APP_IS)
            for ((record, plan) in steps) {
                fun comment(text: String) { append("# ").append(text.replace('\n', ' ').replace('\r', ' ')).append('\n') }
                comment("${record.action}: ${record.packageName} (user ${record.userId})")
                plan.remarks.forEach(::comment)
                plan.notes.forEach { comment("MANUAL: $it") }
                val owner = plan.owner?.takeIf { plan.commands.isNotEmpty() }
                if (owner != null) append("if cana_app_is ").append(listOf(owner.packageName, owner.userId.toString(),
                    owner.uid.toString()).joinToString(" ", transform = ::quote)).append("; then\n")
                plan.commands.forEach { command ->
                    if (owner != null) append("  ")
                    append("run ").append(command.joinToString(" ", transform = ::quote)).append('\n')
                }
                if (owner != null) append("fi\n")
            }
            append("printf 'Recovery finished: %s failed commands; %s manual steps.\\n' \"\$failures\" \"\$manual_steps\"\n")
            append("[ \"\$failures\" -eq 0 ] || exit 1\n[ \"\$manual_steps\" -eq 0 ] || exit 2\n")
        }
    }

    /**
     * cana_app_is PACKAGE USER UID: succeeds when PACKAGE is installed in USER with UID; otherwise prints why the
     * step is skipped and counts it as a manual step. `pm list packages` filters by substring, so the name is
     * compared whole; newer Android versions may print several UIDs separated by commas.
     */
    private val APP_IS = """
        |cana_app_is() {
        |  cana_listed=${'$'}(pm list packages -U --user "${'$'}2" "${'$'}1" 2>/dev/null)
        |  cana_match=
        |  for cana_word in ${'$'}cana_listed; do
        |    case "${'$'}cana_word" in
        |      package:*) if [ "${'$'}cana_word" = "package:${'$'}1" ]; then cana_match=1; else cana_match=; fi ;;
        |      uid:*) if [ -n "${'$'}cana_match" ]; then
        |          case ",${'$'}{cana_word#uid:}," in *",${'$'}3,"*) return 0 ;; esac
        |        fi ;;
        |    esac
        |  done
        |  manual_steps=${'$'}((manual_steps + 1))
        |  printf '%s\n' "Skipped ${'$'}1 (user ${'$'}2): it is not installed there or no longer has UID ${'$'}3, so its old setting was not put back."
        |  return 1
        |}
        |""".trimMargin()

    /** cana_metered UID POLICY: puts a UID back on or off Android's metered data deny (bit 1) and allow (bit 4) lists. */
    private val METERED = """
        |cana_metered() {
        |  uid=${'$'}1; policy=${'$'}2
        |  for pair in restrict-background-blacklist:1 restrict-background-whitelist:4; do
        |    list=${'$'}{pair%%:*}; bit=${'$'}{pair##*:}
        |    listed=${'$'}(cmd netpolicy list "${'$'}list") || return 1
        |    if printf '%s\n' "${'$'}listed" | tr -s ' :' '\n\n' | grep -qx "${'$'}uid"; then current=1; else current=0; fi
        |    if [ ${'$'}((policy & bit)) -ne 0 ]; then wanted=1; else wanted=0; fi
        |    [ "${'$'}current" -eq "${'$'}wanted" ] && continue
        |    if [ "${'$'}wanted" -eq 1 ]; then cmd netpolicy add "${'$'}list" "${'$'}uid" || return 1
        |    else cmd netpolicy remove "${'$'}list" "${'$'}uid" || return 1; fi
        |  done
        |}
        |""".trimMargin()
}
