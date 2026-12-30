package io.github.annusshahzad.solarx.data

/** What the monitor should do after an authentication failure while already logged in. */
enum class SessionRecoveryAction {
    /** Token expired; try saved credentials once. */
    ReconnectOnce,
    /** Wrong password, 403, or lockout; stop and ask the user. */
    Halt,
}

fun sessionRecoveryAction(error: AuthException): SessionRecoveryAction =
    if (error is AuthException.SessionExpired) {
        SessionRecoveryAction.ReconnectOnce
    } else {
        SessionRecoveryAction.Halt
    }
