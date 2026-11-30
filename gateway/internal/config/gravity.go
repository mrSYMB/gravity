package config

import (
	"os"
	"strings"
)

// PrepareGravityEnvironment exposes the private CLI namespace to retained upstream readers.
// The aliases are process-local; encryption and network protocol names remain compatible.
func PrepareGravityEnvironment() {
	for _, entry := range os.Environ() {
		key, value, ok := strings.Cut(entry, "=")
		if !ok || !strings.HasPrefix(key, "GRAVITY_") {
			continue
		}
		suffix := strings.TrimPrefix(key, "GRAVITY_")
		_ = os.Setenv("MULTIGRAVITY_"+suffix, value)
		_ = os.Setenv("MGY_"+suffix, value)
	}
	// Settings whose retained readers use bare names rather than MGY_/MULTIGRAVITY_.
	for _, key := range []string{"CF_WORKER_URL", "CF_TUNNEL_TOKEN", "CF_INVITE_CODE", "CF_PROTOCOL", "CF_EDGE_IP_VERSION", "APNS_RELAY_URL", "FCM_SERVER_KEY", "FCM_DEVICE_TOKEN", "FCM_ENDPOINT", "NOTIFICATION_ICON", "NOTIFICATION_GROUP", "FCM_ENABLE"} {
		if value, ok := os.LookupEnv("GRAVITY_" + key); ok {
			_ = os.Setenv(key, value)
		}
	}

}

// ApplyGravityDefaults selects a direct LAN/Tailscale profile without author-operated services.
// Optional external services require explicit GRAVITY_* settings and user-owned endpoints.
func ApplyGravityDefaults() {
	PrepareGravityEnvironment()
	_ = os.Setenv("GRAVITY_FORK", "1")
	_ = os.Setenv("MULTIGRAVITY_NO_UPDATE_CHECK", "1")
	for target, source := range map[string]string{
		"CF_TUNNEL_ENABLED":          "GRAVITY_CF_TUNNEL_ENABLED",
		"APNS_ENABLED":               "GRAVITY_APNS_ENABLED",
		"NOTIFICATION_ENABLE":        "GRAVITY_NOTIFICATION_ENABLE",
		"FCM_ENABLE":                 "GRAVITY_FCM_ENABLED",
		"LIVE_ACTIVITY_PUSH_ENABLED": "GRAVITY_LIVE_ACTIVITY_PUSH_ENABLED",
	} {
		value := strings.TrimSpace(os.Getenv(source))
		if value == "" {
			value = "0"
		}
		_ = os.Setenv(target, value)
	}
	if os.Getenv("GRAVITY_CUSTOM_RELAY_ENDPOINT") == "" {
		_ = os.Unsetenv("MGY_CUSTOM_RELAY_ENDPOINT")
		_ = os.Unsetenv("MGY_CUSTOM_RELAY_TOKEN")
	}
}

func IsGravityFork() bool { return os.Getenv("GRAVITY_FORK") == "1" }

func gravityFlag(name string) bool {
	switch strings.ToLower(strings.TrimSpace(os.Getenv(name))) {
	case "1", "true", "yes", "on":
		return true
	default:
		return false
	}
}

func GravityFCMAllowed() bool {
	return !IsGravityFork() || (gravityFlag("GRAVITY_NOTIFICATION_ENABLE") && gravityFlag("GRAVITY_FCM_ENABLED") && strings.TrimSpace(os.Getenv("GRAVITY_FCM_SERVER_KEY")) != "")
}

func GravityAPNSAllowed() bool {
	return !IsGravityFork() || (gravityFlag("GRAVITY_NOTIFICATION_ENABLE") && gravityFlag("GRAVITY_APNS_ENABLED") && strings.TrimSpace(os.Getenv("GRAVITY_APNS_RELAY_URL")) != "")
}

func GravityPushAllowed() bool {
	return !IsGravityFork() || GravityFCMAllowed() || GravityAPNSAllowed()
}
