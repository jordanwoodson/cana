package io.github.samolego.canta

/**
 * The application id of the running Cana build: [CANTA_PACKAGE_NAME] for release builds,
 * `io.github.jordanwoodson.cana.debug` for debug builds. Cana must never act on itself, and its
 * Shizuku service is found through this id.
 *
 * Set by whoever starts the process: CantaApplication from its Context and ShellUserService from the
 * Context Shizuku hands it. Until then (host tests, Shizuku servers older than v13) it is the release id.
 */
object CanaPackage {
    private val validName = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+")

    @Volatile
    var name: String = CANTA_PACKAGE_NAME
        set(value) {
            require(validName.matches(value)) { "Invalid package name" }
            field = value
        }
}
