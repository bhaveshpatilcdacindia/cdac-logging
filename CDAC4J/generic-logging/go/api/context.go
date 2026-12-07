package api

import "context"

type contextMapKey struct{}

// WithContextValue returns a derived context carrying an immutable copy of logging context values.
func WithContextValue(ctx context.Context, key, value string) context.Context {
	if ctx == nil {
		ctx = context.Background()
	}
	if key == "" {
		return ctx
	}
	cloned := ContextFrom(ctx)
	cloned[key] = value
	return context.WithValue(ctx, contextMapKey{}, cloned)
}

// WithContextValues merges multiple key-value pairs into a derived context.
func WithContextValues(ctx context.Context, values map[string]string) context.Context {
	if ctx == nil {
		ctx = context.Background()
	}
	if len(values) == 0 {
		return ctx
	}
	cloned := ContextFrom(ctx)
	for k, v := range values {
		if k != "" {
			cloned[k] = v
		}
	}
	return context.WithValue(ctx, contextMapKey{}, cloned)
}

// WithCorrelationID attaches a correlationId to the context for downstream log correlation.
func WithCorrelationID(ctx context.Context, correlationID string) context.Context {
	return WithContextValue(ctx, "correlationId", correlationID)
}

// ContextFrom extracts a defensive copy of the logging context map from ctx.
func ContextFrom(ctx context.Context) map[string]string {
	out := make(map[string]string)
	if ctx == nil {
		return out
	}
	if existing, ok := ctx.Value(contextMapKey{}).(map[string]string); ok {
		for k, v := range existing {
			out[k] = v
		}
	}
	return out
}
