package com.smartbattery.alert

// Code 12: the always-on monitor service was removed. Background work is
// now event-driven, like Telegram — a manifest receiver plus a 15-minute
// AlarmManager check chain while charging, and the 15-minute WorkManager
// backup while discharging. No persistent service, no ongoing
// notification; only Autostart + No restrictions are needed. This file
// is intentionally empty and can be deleted from the repo entirely
// (the GitHub MCP server has a delete_file tool for that).
