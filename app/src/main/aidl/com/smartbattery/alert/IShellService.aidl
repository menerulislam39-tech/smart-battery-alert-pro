package com.smartbattery.alert;

/**
 * Runs one shell command with the Shizuku (shell/root) identity and
 * returns its exit code (0 = success, anything else = failure).
 * Implemented by ShellUserService, which Shizuku runs in a privileged
 * process — this is the supported replacement for the removed
 * Shizuku.newProcess API (private in Shizuku API 13.1.5, "Prepare to
 * remove Shizuku#newProcess" in the official changelog).
 *
 * destroy() is the method the Shizuku server itself defines
 * (transaction code 16777115, i.e. id 16777114 in AIDL — the code is
 * the id plus FIRST_CALL_TRANSACTION): the server calls it when the
 * service is replaced, and the app calls it after a one-shot command
 * because unbindUserService alone does not kill the process (official
 * README; the official demo defines destroy() the same way).
 * runCommand keeps id 1 — the same transaction code it had when it
 * was the only method here. When one method has an explicit id, every
 * method needs one (the official demo does the same).
 */
interface IShellService {
    void destroy() = 16777114;
    int runCommand(in String[] command) = 1;
}
