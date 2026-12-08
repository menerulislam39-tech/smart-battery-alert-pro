package com.smartbattery.alert;

/**
 * Runs one shell command with the Shizuku (shell/root) identity and
 * returns its exit code (0 = success, anything else = failure).
 * Implemented by ShellUserService, which Shizuku runs in a privileged
 * process — this is the supported replacement for the removed
 * Shizuku.newProcess API (private in Shizuku API 13.1.5, "Prepare to
 * remove Shizuku#newProcess" in the official changelog).
 */
interface IShellService {
    int runCommand(in String[] command);
}
