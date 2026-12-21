package cockpit

import (
	"bufio"
	"flag"
	"fmt"
	"os"
	"strconv"
	"strings"
	"text/tabwriter"
	"time"
)


// RunCockpitCmd handles the "mgy cockpit" CLI command and subcommands.
func RunCockpitCmd(args []string) {
	if len(args) == 0 {
		runCockpitInteractiveWizard()
		return
	}

	switch args[0] {
	case "status", "info":
		runCockpitStatusCmd()
	case "token", "set-token":
		runCockpitTokenCmd(args[1:])
	case "enable":
		runCockpitEnableCmd()
	case "restart":
		runCockpitRestartCmd()
	case "test":
		runCockpitTestCmd()
	case "wizard", "config":
		runCockpitInteractiveWizard()
	case "help", "-h", "--help":
		runCockpitHelpCmd()
	default:
		fmt.Fprintf(os.Stderr, "❌ 未知子命令: mgy cockpit %s\n\n", args[0])
		runCockpitHelpCmd()
		os.Exit(1)
	}
}

func runCockpitHelpCmd() {
	fmt.Print(`Gravity - Cockpit Tools Configuration Utility

Usage:
  gravity cockpit [subcommand] [flags]

Commands:
  gravity cockpit                  Launch interactive setup wizard for HTTP report service & token
  gravity cockpit status           Check Cockpit Tools process, listening ports, and token health
  gravity cockpit token <token>    Set access token and enable HTTP report service
  gravity cockpit token -g         Generate a 32-char secure token and save it
  gravity cockpit enable           Enable HTTP report service (report_enabled: true)
  gravity cockpit restart          Restart Cockpit Tools desktop process to load new settings
  gravity cockpit test             Test HTTP report endpoint connectivity and fetch quota data
  gravity cockpit help             Show this help message
`)
}

func runCockpitStatusCmd() {
	fmt.Println("================================================================================")
	fmt.Println("Cockpit Tools Status & Configuration Check")
	fmt.Println("================================================================================")

	dataDir, err := GetCockpitDataDir()
	if err != nil {
		fmt.Fprintf(os.Stderr, "❌ Failed to resolve Cockpit data directory: %v\n", err)
		return
	}
	fmt.Printf("📁 Data dir: %s\n", dataDir)

	// 1. Process status
	isRunning := isCockpitProcessRunning()
	var serverInfo *CockpitServerInfo
	if sInfo, sErr := ReadRawCockpitServerInfo(); sErr == nil {
		serverInfo = sInfo
	}

	cfg, _ := getCockpitConfig()
	reportPort := 18081
	reportEnabled := false
	reportToken := ""
	if cfg != nil {
		if cfg.ReportPort > 0 {
			reportPort = cfg.ReportPort
		}
		reportEnabled = cfg.ReportEnabled
		reportToken = cfg.ReportToken
	}

	w := tabwriter.NewWriter(os.Stdout, 0, 0, 3, ' ', 0)
	fmt.Fprintln(w, "Component\tConfig Status\tNetwork & Health")
	fmt.Fprintln(w, "---------\t-------------\t----------------")

	// Process row
	if isRunning {
		pidDesc := "Running"
		if serverInfo != nil && serverInfo.PID > 0 {
			pidDesc = fmt.Sprintf("Running (PID: %d)", serverInfo.PID)
		}
		fmt.Fprintf(w, "Cockpit Process\tInstalled\t✅ %s\n", pidDesc)
	} else {
		fmt.Fprintf(w, "Cockpit Process\tNot running\t⚠️ Not started (run `gravity cockpit restart` to start)\n")
	}

	// WebSocket row
	wsPort := 19528
	if serverInfo != nil && serverInfo.WsPort > 0 {
		wsPort = serverInfo.WsPort
	}
	wsListening := IsCockpitListening(wsPort, 400*time.Millisecond)
	if wsListening {
		fmt.Fprintf(w, "WebSocket Service\tPort: %d\t✅ ws://127.0.0.1:%d reachable\n", wsPort, wsPort)
	} else {
		fmt.Fprintf(w, "WebSocket Service\tPort: %d\t❌ Port not responding\n", wsPort)
	}

	// HTTP Report service row
	reportListening := IsCockpitListening(reportPort, 400*time.Millisecond)
	var reportStatusStr string
	if reportEnabled {
		if reportListening {
			reportStatusStr = fmt.Sprintf("✅ Port %d listening", reportPort)
		} else {
			reportStatusStr = fmt.Sprintf("⚠️ Port %d not listening (restart Cockpit Tools to apply)", reportPort)
		}
	} else {
		reportStatusStr = fmt.Sprintf("❌ Disabled (report_enabled: false, port %d not listening)", reportPort)
	}
	enabledDesc := "Enabled"
	if !reportEnabled {
		enabledDesc = "Disabled"
	}
	fmt.Fprintf(w, "HTTP Report Service\tState: %s (Port: %d)\t%s\n", enabledDesc, reportPort, reportStatusStr)

	// Token row
	var tokenDesc string
	if reportToken == "" {
		tokenDesc = "❌ Not configured (empty token)"
	} else if reportToken == "change-this-token" {
		tokenDesc = "⚠️ Default placeholder (change-this-token, inactive)"
	} else {
		masked := reportToken
		if len(masked) > 8 {
			masked = masked[:4] + "...." + masked[len(masked)-4:]
		}
		tokenDesc = fmt.Sprintf("✅ Configured (%s)", masked)
	}
	fmt.Fprintf(w, "Access Token\t%s\t%s\n", redactTokenDisplay(reportToken), tokenDesc)

	w.Flush()
	fmt.Println("================================================================================")

	// Summary and actionable advice
	if !reportEnabled || reportToken == "" || reportToken == "change-this-token" || !reportListening {
		fmt.Println("💡 Recommendations:")
		if !reportEnabled {
			fmt.Println("   • HTTP report service is disabled; mobile clients cannot trigger quota refreshes.")
			fmt.Println("     -> Run `gravity cockpit enable` to enable it.")
		}
		if reportToken == "" || reportToken == "change-this-token" {
			fmt.Println("   • Access token is missing or still set to 'change-this-token'.")
			fmt.Println("     -> Run `gravity cockpit token -g` to generate and save a secure token.")
		}
		if reportEnabled && !reportListening {
			fmt.Println("   • HTTP report service is enabled but not listening; restart Cockpit Tools to load changes.")
			fmt.Println("     -> Run `gravity cockpit restart` to restart the app.")
		}
		fmt.Println("   • Or run `gravity cockpit` to complete setup via the interactive wizard.")
	} else {
		// Try verifying endpoint
		if err := QueryReport(reportPort, reportToken); err == nil {
			fmt.Println("🎉 All checks passed! HTTP report service and token verification succeeded.")
		} else {
			fmt.Printf("⚠️  HTTP report service returned an error: %v\n", err)
			fmt.Println("   Verify that the token matches the one shown in Cockpit Tools.")
		}
	}
	fmt.Println("================================================================================")
}

func redactTokenDisplay(t string) string {
	if t == "" {
		return "(empty)"
	}
	if t == "change-this-token" {
		return "change-this-token"
	}
	if len(t) <= 8 {
		return "********"
	}
	return t[:3] + "..." + t[len(t)-3:]
}

func runCockpitTokenCmd(args []string) {
	fs := flag.NewFlagSet("token", flag.ExitOnError)
	genFlag := fs.Bool("g", false, "Generate a 32-char secure random token")
	genLongFlag := fs.Bool("generate", false, "Generate a 32-char secure random token")
	restartFlag := fs.Bool("restart", true, "Automatically restart Cockpit Tools after saving")
	_ = fs.Parse(args)

	var token string
	if *genFlag || *genLongFlag {
		token = GenerateSecureToken()
		fmt.Printf("🔑 Generated secure token: %s\n", token)
	} else if len(fs.Args()) > 0 {
		token = strings.TrimSpace(fs.Args()[0])
	} else {
		// Prompt user interactively
		fmt.Print("Enter new Cockpit access token (or 'g' to auto-generate): ")
		reader := bufio.NewReader(os.Stdin)
		input, _ := reader.ReadString('\n')
		input = strings.TrimSpace(input)
		if input == "g" || input == "gen" || input == "" {
			token = GenerateSecureToken()
			fmt.Printf("🔑 Generated random token: %s\n", token)
		} else {
			token = input
		}
	}

	if token == "" {
		fmt.Fprintf(os.Stderr, "❌ Token cannot be empty\n")
		os.Exit(1)
	}

	cfg, _ := getCockpitConfig()
	port := 18081
	if cfg != nil && cfg.ReportPort > 0 {
		port = cfg.ReportPort
	}

	if err := SaveCockpitReportSettings(true, port, token); err != nil {
		fmt.Fprintf(os.Stderr, "❌ Failed to save configuration: %v\n", err)
		os.Exit(1)
	}

	fmt.Println("✅ Saved token to ~/.antigravity_cockpit/config.json and enabled HTTP report service.")
	fmt.Println("   • Report port:  ", port)
	fmt.Println("   • Access token: ", redactTokenDisplay(token))

	if *restartFlag && isCockpitProcessRunning() {
		fmt.Println("🔄 Restarting Cockpit Tools to apply new configuration...")
		if err := RestartCockpitApp(); err != nil {
			fmt.Fprintf(os.Stderr, "⚠️  Failed to restart Cockpit Tools: %v. Please restart it manually.\n", err)
		} else {
			fmt.Println("⏳ Waiting for service port...")
			if waitForPortListening(port, 6*time.Second) {
				fmt.Printf("✅ Cockpit Tools restarted; port %d is now listening.\n", port)
				if qErr := QueryReport(port, token); qErr == nil {
					fmt.Println("🎉 HTTP report connectivity check passed (HTTP 200 OK)!")
				}
			} else {
				fmt.Println("ℹ️  App restarted; if the port is not listening yet, check Cockpit Tools settings.")
			}
		}
	} else {
		fmt.Println("💡 Tip: Restart Cockpit Tools to apply changes (`gravity cockpit restart`).")
	}
}

func runCockpitEnableCmd() {
	cfg, err := getCockpitConfig()
	if err != nil {
		fmt.Fprintf(os.Stderr, "❌ Failed to read Cockpit config: %v\n", err)
		os.Exit(1)
	}

	port := 18081
	if cfg.ReportPort > 0 {
		port = cfg.ReportPort
	}
	token := strings.TrimSpace(cfg.ReportToken)
	if token == "" || token == "change-this-token" {
		token = GenerateSecureToken()
		fmt.Printf("🔑 Default token detected; generated secure token: %s\n", token)
	}

	if err := SaveCockpitReportSettings(true, port, token); err != nil {
		fmt.Fprintf(os.Stderr, "❌ Failed to enable HTTP report service: %v\n", err)
		os.Exit(1)
	}

	fmt.Println("✅ Enabled HTTP report service (report_enabled: true).")
	if isCockpitProcessRunning() {
		fmt.Println("🔄 Restarting Cockpit Tools to apply changes...")
		if err := RestartCockpitApp(); err == nil && waitForPortListening(port, 6*time.Second) {
			fmt.Printf("✅ Cockpit Tools restarted; HTTP report port %d is online.\n", port)
		} else {
			fmt.Println("💡 Tip: Run `gravity cockpit restart` or restart Cockpit Tools manually.")
		}
	}
}

func runCockpitRestartCmd() {
	fmt.Println("🔄 Restarting Cockpit Tools...")
	if err := RestartCockpitApp(); err != nil {
		fmt.Fprintf(os.Stderr, "❌ Restart failed: %v\n", err)
		os.Exit(1)
	}

	cfg, _ := getCockpitConfig()
	port := 18081
	if cfg != nil && cfg.ReportPort > 0 {
		port = cfg.ReportPort
	}

	fmt.Printf("⏳ Waiting for Cockpit Tools to listen on port %d...\n", port)
	if waitForPortListening(port, 7*time.Second) {
		fmt.Printf("✅ Cockpit Tools started; port %d is listening.\n", port)
		if cfg != nil && cfg.ReportToken != "" && cfg.ReportToken != "change-this-token" {
			if qErr := QueryReport(port, cfg.ReportToken); qErr == nil {
				fmt.Println("🎉 HTTP report service connectivity verified!")
			}
		}
	} else {
		fmt.Println("ℹ️  Cockpit Tools started. If the port is not listening, verify HTTP report service is enabled in Cockpit Tools.")
	}
}

func runCockpitTestCmd() {
	cfg, err := getCockpitConfig()
	if err != nil {
		fmt.Fprintf(os.Stderr, "❌ Failed to read Cockpit config: %v\n", err)
		os.Exit(1)
	}

	port := 18081
	if cfg.ReportPort > 0 {
		port = cfg.ReportPort
	}
	token := cfg.ReportToken
	if token == "" {
		fmt.Fprintf(os.Stderr, "❌ Token is not configured. Run `gravity cockpit token <token>` or `gravity cockpit` first.\n")
		os.Exit(1)
	}

	fmt.Printf("🧪 Testing connection: http://127.0.0.1:%d/report?token=%s ...\n", port, redactTokenDisplay(token))
	start := time.Now()
	err = QueryReport(port, token)
	if err != nil {
		fmt.Fprintf(os.Stderr, "❌ Test failed: %v\n", err)
		if strings.Contains(err.Error(), "connection refused") || !IsCockpitListening(port, time.Second) {
			fmt.Println("   • Cause: Port is not listening. Run `gravity cockpit restart` if you just changed settings.")
		} else if strings.Contains(err.Error(), "401") {
			fmt.Println("   • Cause: Token authentication failed. Check that the token matches Cockpit Tools.")
		}
		os.Exit(1)
	}

	fmt.Printf("✅ Test succeeded in %v.\n", time.Since(start).Round(time.Millisecond))
	fmt.Println("📱 Mobile clients and Gravity gateway can now fetch quota data.")
}

func runCockpitInteractiveWizard() {
	reader := bufio.NewReader(os.Stdin)

	fmt.Println("================================================================================")
	fmt.Println("Gravity - Cockpit Tools Interactive Setup Wizard")
	fmt.Println("================================================================================")
	fmt.Println("This wizard configures the Cockpit Tools HTTP report service and access token")
	fmt.Println("so Gravity can monitor and refresh account quotas.")
	fmt.Println("================================================================================")

	// Step 0: inspect current environment
	cfg, _ := getCockpitConfig()
	currentPort := 18081
	currentEnabled := false
	currentToken := "change-this-token"
	if cfg != nil {
		if cfg.ReportPort > 0 {
			currentPort = cfg.ReportPort
		}
		currentEnabled = cfg.ReportEnabled
		if cfg.ReportToken != "" {
			currentToken = cfg.ReportToken
		}
	}

	isProcessRunning := isCockpitProcessRunning()
	portListening := IsCockpitListening(currentPort, 300*time.Millisecond)

	fmt.Println("📋 Current Status:")
	procStatus := "❌ Not running"
	if isProcessRunning {
		procStatus = "✅ Running"
	}
	fmt.Printf("   • Cockpit Tools process:      %s\n", procStatus)

	enabledStatus := "⚠️  Disabled (report_enabled: false)"
	if currentEnabled {
		enabledStatus = "✅ Enabled"
	}
	fmt.Printf("   • HTTP report service:        %s\n", enabledStatus)

	listenStatus := "❌ Not listening"
	if portListening {
		listenStatus = "✅ Listening"
	}
	fmt.Printf("   • Report port (127.0.0.1:%d): %s\n", currentPort, listenStatus)

	tokenStatus := "⚠️  Default placeholder (inactive)"
	if currentToken != "" && currentToken != "change-this-token" {
		tokenStatus = fmt.Sprintf("✅ Configured (%s)", redactTokenDisplay(currentToken))
	}
	fmt.Printf("   • Access token:               %s\n", tokenStatus)
	fmt.Println("--------------------------------------------------------------------------------")

	// Step 1: Enable HTTP Report Service
	fmt.Printf("\n[1/3] Enable HTTP report service? (Y/n) [Y]: ")
	enableInput, _ := reader.ReadString('\n')
	enableInput = strings.TrimSpace(strings.ToLower(enableInput))
	targetEnabled := true
	if enableInput == "n" || enableInput == "no" {
		targetEnabled = false
	}

	// Step 2: Configure Port
	fmt.Printf("[2/3] Confirm HTTP report port [Enter to keep %d]: ", currentPort)
	portInput, _ := reader.ReadString('\n')
	portInput = strings.TrimSpace(portInput)
	targetPort := currentPort
	if portInput != "" {
		if p, err := strconv.Atoi(portInput); err == nil && p > 0 && p < 65536 {
			targetPort = p
		} else {
			fmt.Printf("⚠️  Invalid port, keeping %d\n", currentPort)
		}
	}

	// Step 3: Configure Token
	fmt.Printf("\n[3/3] Configure access token:\n")
	if currentToken == "change-this-token" {
		fmt.Println("   💡 Tip: Current token is the default placeholder 'change-this-token'.")
	}
	fmt.Println("   • Press Enter: keep current value")
	fmt.Println("   • Enter 'g' or 'gen': auto-generate a 32-char secure token (recommended)")
	fmt.Println("   • Enter custom string: use as new token")
	fmt.Print("   Choice or token: ")
	tokenInput, _ := reader.ReadString('\n')
	tokenInput = strings.TrimSpace(tokenInput)

	targetToken := currentToken
	if tokenInput == "g" || tokenInput == "gen" {
		targetToken = GenerateSecureToken()
		fmt.Printf("   🔑 Generated secure token: %s\n", targetToken)
	} else if tokenInput != "" {
		targetToken = tokenInput
		fmt.Printf("   🔑 Custom token set: %s\n", redactTokenDisplay(targetToken))
	} else if targetToken == "change-this-token" {
		fmt.Print("   ⚠️  Still using default placeholder. Auto-generate a secure token? [Y/n]: ")
		gConfirm, _ := reader.ReadString('\n')
		gConfirm = strings.TrimSpace(strings.ToLower(gConfirm))
		if gConfirm != "n" && gConfirm != "no" {
			targetToken = GenerateSecureToken()
			fmt.Printf("   🔑 Generated secure token: %s\n", targetToken)
		}
	}

	// Save configuration
	fmt.Println("\n💾 Saving configuration...")
	if err := SaveCockpitReportSettings(targetEnabled, targetPort, targetToken); err != nil {
		fmt.Fprintf(os.Stderr, "❌ Failed to save configuration: %v\n", err)
		return
	}
	fmt.Println("✅ Saved configuration to ~/.antigravity_cockpit/config.json!")
	fmt.Println("--------------------------------------------------------------------------------")

	// Step 4: Restart application
	fmt.Println("⚠️  Cockpit Tools must be restarted for HTTP report settings to take effect.")
	fmt.Print("Restart Cockpit Tools now? [Y/n]: ")
	restartInput, _ := reader.ReadString('\n')
	restartInput = strings.TrimSpace(strings.ToLower(restartInput))

	if restartInput != "n" && restartInput != "no" {
		fmt.Println("\n🔄 Restarting Cockpit Tools...")
		if err := RestartCockpitApp(); err != nil {
			fmt.Printf("⚠️  Auto-restart failed: %v\n", err)
			fmt.Println("   Please quit Cockpit Tools from the system tray/Dock and reopen it manually.")
		} else {
			fmt.Print("⏳ Waiting for HTTP report service")
			online := false
			for i := 0; i < 8; i++ {
				time.Sleep(600 * time.Millisecond)
				fmt.Print(".")
				if IsCockpitListening(targetPort, 300*time.Millisecond) {
					online = true
					break
				}
			}
			fmt.Println()

			if online {
				fmt.Printf("✅ Port 127.0.0.1:%d is listening!\n", targetPort)
				fmt.Println("🧪 Testing HTTP report connectivity...")
				if err := QueryReport(targetPort, targetToken); err == nil {
					fmt.Println("🎉 HTTP report endpoint verified (HTTP 200 OK)!")
				} else {
					fmt.Printf("ℹ️  Connected, query returned: %v\n", err)
				}
			} else {
				fmt.Println("ℹ️  Cockpit Tools restarted. If the port is not listening yet, check Cockpit Tools settings.")
			}
		}
	} else {
		fmt.Println("\n💡 Changes saved. Restart Cockpit Tools manually when ready.")
	}

	fmt.Println("================================================================================")
	fmt.Println("🚀 Setup complete! Useful commands:")
	fmt.Println("   • Start gateway:         gravity (or gravity run)")
	fmt.Println("   • Check Cockpit status:  gravity cockpit status")
	fmt.Println("   • Show pairing QR code:  gravity pair")
	fmt.Println("================================================================================")
}

func waitForPortListening(port int, timeout time.Duration) bool {
	deadline := time.Now().Add(timeout)
	for time.Now().Before(deadline) {
		if IsCockpitListening(port, 300*time.Millisecond) {
			return true
		}
		time.Sleep(300 * time.Millisecond)
	}
	return IsCockpitListening(port, 300*time.Millisecond)
}
