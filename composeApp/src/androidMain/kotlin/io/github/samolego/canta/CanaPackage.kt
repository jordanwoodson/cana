package io.github.samolego.canta

/**
 * The application id of the running Cana build: [CANTA_PACKAGE_NAME] for release builds,
 * `io.github.jordanwoodson.cana.debug` for debug builds. Cana must never act on itself, and its
 * Shizuku service, recovery provider and recovery script are all found through this id.
 *
 * Set by whoever starts the process: CantaApplication from its Context, ShellUserService from the
 * Context Shizuku hands it, and PrivacyRecovery from [ENVIRONMENT_VARIABLE]. Until then (host tests,
 * Shizuku servers older than v13, recovery scripts exported before debug builds had their own id)
 * it is the release id.
 */
object CanaPackage {
    const val ENVIRONMENT_VARIABLE = "CANA_PACKAGE"
    private val validName = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+")

    @Volatile
    var name: String = CANTA_PACKAGE_NAME
        set(value) {
            require(validName.matches(value)) { "Invalid package name" }
            field = value
        }
}
