package main

import (
	"context"
	"errors"
	"flag"
	"fmt"
	"os"
	"path/filepath"
	"strings"

	"github.com/cdac/logging/api"
	"github.com/cdac/logging/core"
	"github.com/cdac/logging/logging"
)

func main() {
	vectorPath := flag.String("vector", "", "path to compatibility vector JSON")
	outDir := flag.String("out", "", "output directory")
	flag.Parse()

	if *vectorPath == "" || *outDir == "" {
		fmt.Fprintln(os.Stderr, "Usage: compat --vector <file> --out <dir>")
		os.Exit(2)
	}
	if err := ExecuteVector(*vectorPath, *outDir); err != nil {
		fmt.Fprintf(os.Stderr, "Error: %v\n", err)
		os.Exit(1)
	}
}

func ExecuteVector(vectorPath, outDir string) error {
	if err := os.MkdirAll(outDir, 0o755); err != nil {
		return err
	}
	absOut, err := filepath.Abs(outDir)
	if err != nil {
		return err
	}
	normOut := filepath.ToSlash(absOut)

	rawBytes, err := os.ReadFile(vectorPath)
	if err != nil {
		return err
	}
	raw := strings.ReplaceAll(string(rawBytes), "${OUT_DIR}", normOut)
	vector, err := core.ParseYAMLObject(raw)
	if err != nil {
		return err
	}

	var cfg core.Config
	if yamlName, ok := vector["yamlConfigFile"].(string); ok && yamlName != "" {
		yamlPath := filepath.Join(filepath.Dir(vectorPath), yamlName)
		yBytes, err := os.ReadFile(yamlPath)
		if err != nil {
			return err
		}
		yRaw := strings.ReplaceAll(string(yBytes), "${OUT_DIR}", normOut)
		cfg, err = core.LoadYAMLString(yRaw)
		if err != nil {
			return err
		}
	} else if cfgMap, ok := vector["config"].(map[string]any); ok {
		cfg = core.ConfigFromMap(cfgMap)
	}

	mgr, err := logging.NewManager(cfg)
	if err != nil {
		return err
	}
	defer mgr.Shutdown()

	ops, _ := vector["operations"].([]any)
	for _, rawOp := range ops {
		op, ok := rawOp.(map[string]any)
		if !ok {
			continue
		}
		loggerName := fmt.Sprint(op["logger"])
		lvl, _ := api.ParseLevel(fmt.Sprint(op["level"]), api.InfoLevel)
		msg := fmt.Sprint(op["message"])

		var opts []api.LogOption
		if mName, ok := op["marker"].(string); ok && mName != "" {
			opts = append(opts, api.WithMarker(api.NewMarker(mName)))
		}
		if fields, ok := op["fields"].(map[string]any); ok && len(fields) > 0 {
			opts = append(opts, api.WithFields(fields))
		}
		if errMsg, ok := op["errorMessage"].(string); ok && errMsg != "" {
			opts = append(opts, api.WithError(errors.New(errMsg)))
		}

		var args []any
		if rawArgs, ok := op["args"].([]any); ok {
			args = rawArgs
		}

		ctx := context.Background()
		if rawCtx, ok := op["context"].(map[string]any); ok && len(rawCtx) > 0 {
			strMap := make(map[string]string, len(rawCtx))
			for k, v := range rawCtx {
				strMap[k] = fmt.Sprint(v)
			}
			ctx = api.WithContextValues(ctx, strMap)
		}

		mgr.GetLogger(loggerName).Log(ctx, lvl, msg, args, opts...)
	}
	return nil
}
