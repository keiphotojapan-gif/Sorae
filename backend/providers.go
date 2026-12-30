package main

import (
	"bytes"
	"context"
	"encoding/json"
	"errors"
	"io"
	"net/http"
	"time"
)

// One bounded, redirect-free transport for provider adapters. No provider
// bodies, URLs, credentials or prompts are returned as error messages.
var (
	errProviderUnavailable = errors.New("provider_unavailable")
	errProviderInvalid = errors.New("provider_invalid_response")
	errProviderLimit = errors.New("provider_rate_limit")
)

func newProviderHTTPClient() *http.Client {
	return &http.Client{Timeout: 12 * time.Second, CheckRedirect: func(*http.Request, []*http.Request) error {
		return http.ErrUseLastResponse
	}}
}

func providerJSON(ctx context.Context, client *http.Client, method, endpoint string, body any, headers map[string]string, limit int64, out any) error {
	var payload io.Reader
	if body != nil {
		encoded, err := json.Marshal(body)
		if err != nil { return errProviderInvalid }
		payload = bytes.NewReader(encoded)
	}
	req, err := http.NewRequestWithContext(ctx, method, endpoint, payload)
	if err != nil { return errProviderUnavailable }
	req.Header.Set("Accept", "application/json")
	if body != nil { req.Header.Set("Content-Type", "application/json") }
	for key, value := range headers {
		if value != "" { req.Header.Set(key,value) }
	}
	resp, err := client.Do(req)
	if err != nil { return errProviderUnavailable }
	defer resp.Body.Close()
	if resp.StatusCode == http.StatusTooManyRequests { return errProviderLimit }
	if resp.StatusCode != http.StatusOK { return errProviderUnavailable }
	raw, err := io.ReadAll(io.LimitReader(resp.Body,limit+1))
	if err != nil || int64(len(raw)) > limit || json.Unmarshal(raw,out) != nil {
		return errProviderInvalid
	}
	return nil
}
