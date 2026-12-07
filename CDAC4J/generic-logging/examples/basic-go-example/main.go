package main

import (
	"context"
	"errors"
	"os"
	"path/filepath"

	"github.com/cdac/logging/logging"
)

func main() {
	sharedCfg := filepath.Join("..", "shared-logging.yaml")
	if os.Getenv("CDAC_LOGGING_CONFIG") == "" {
		_ = os.Setenv("CDAC_LOGGING_CONFIG", sharedCfg)
	}

	mgr, err := logging.NewManagerFromDefault()
	if err != nil {
		panic(err)
	}
	defer mgr.Shutdown()

	logger := mgr.GetLogger("com.cdac.example.auth.LoginService")
	ctx := logging.WithCorrelation(context.Background(), "shared-req-101")
	ctx = logging.WithContextValue(ctx, "tenant", "cdac")

	logger.DebugCtx(ctx, "Debug trace enabled for auth logger")
	logger.Log(
		ctx,
		logging.InfoLevel,
		"User {} authenticated",
		[]any{"alice"},
		logging.WithFields(map[string]any{"method": "oauth2", "mfa": true}),
		logging.WithMarker(logging.NewMarker("AUTH")),
	)
	logger.ErrorCtx(ctx, "Authentication failed for {}", errors.New("identity provider timeout"), "alice")
}
