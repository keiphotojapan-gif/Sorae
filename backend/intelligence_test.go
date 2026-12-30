package main

import (
	"context"
	"encoding/json"
	"io"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"sync/atomic"
	"testing"
	"time"
)

func TestIntelligenceBudgetSurvivesRestart(t *testing.T) {
	path:=filepath.Join(t.TempDir(),"quota.json")
	now:=time.Unix(1900000000,0)
	b:=&intelligenceBudget{path:path,max:2}
	if b.reserve(now)!=nil||b.reserve(now)!=nil{t.Fatal("reservation failed")}
	restarted:=&intelligenceBudget{path:path,max:2}
	if restarted.reserve(now)!=errProviderLimit{t.Fatal("budget reset")}
	if restarted.reserve(now.Add(24*time.Hour+time.Second))!=nil{t.Fatal("expired quota did not reset")}
	if err:=os.WriteFile(path,[]byte("bad"),0600);err!=nil{t.Fatal(err)}
	if restarted.reserve(now)==nil{t.Fatal("corrupt quota did not fail closed")}
}

func TestIntelligencePrivateGateway(t *testing.T) {
	var count atomic.Int32
	upstream:=httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter,r *http.Request){
		count.Add(1)
		b,_:=io.ReadAll(r.Body)
		if r.Header.Get("x-goog-api-key")!="server-only"||r.Header.Get("Authorization")!=""||r.URL.RawQuery!=""{t.Error("unexpected credential forwarding")}
		for _,bad:=range []string{"owner-identity","private prompt","private history","client-token","server-only","tools"}{
			if strings.Contains(string(b),bad){t.Errorf("unexpected private field %s",bad)}
		}
		w.Header().Set("Content-Type","application/json")
		_ = json.NewEncoder(w).Encode(map[string]any{"candidates":[]any{map[string]any{"finishReason":"STOP","content":map[string]any{"parts":[]any{map[string]string{"text":"{\"intro\":\"Welcome to your music mix.\"}"}}}}}})
	}))
	defer upstream.Close()
	s:=&intelligenceService{enabled:true,key:"server-only",endpoint:upstream.URL,client:newProviderHTTPClient(),
		auth:func(r *http.Request)string{if r.Header.Get("Authorization")=="Bearer client-token"{return "owner-identity"};return ""},
		allowed:map[string]bool{"owner-identity":true},budget:&intelligenceBudget{path:filepath.Join(t.TempDir(),"quota.json"),max:2},
		global:newIPRateLimiter(time.Minute,10,1),perUser:newIPRateLimiter(time.Minute,10,10),perIP:newIPRateLimiter(time.Minute,10,10),
		cache:map[string]intelligenceCached{},inFlight:make(chan struct{},1)}
	call:=func(body,auth string) *httptest.ResponseRecorder {
		r:=httptest.NewRequest("POST","/api/intelligence/dj",strings.NewReader(body));r.Header.Set("Authorization",auth)
		w:=httptest.NewRecorder();s.handle("dj",w,r);return w
	}
	if call("{\"cue\":\"personal\",\"language\":\"en\"}","").Code!=401{t.Fatal("anonymous accepted")}
	if call("{\"cue\":\"personal\",\"language\":\"en\",\"prompt\":\"private prompt\"}","Bearer client-token").Code!=400{t.Fatal("raw prompt accepted")}
	if call("{\"cue\":\"private history\",\"language\":\"en\"}","Bearer client-token").Code!=400{t.Fatal("invalid cue accepted")}
	for i:=0;i<2;i++{w:=call("{\"cue\":\"personal\",\"language\":\"en\"}","Bearer client-token");if w.Code!=200||!strings.Contains(w.Body.String(),"Welcome"){t.Fatalf("DJ failed: %d %s",w.Code,w.Body.String())}}
	if count.Load()!=1{t.Fatal("cache did not prevent duplicate paid-path calls")}
	delete(s.allowed,"owner-identity")
	if call("{\"cue\":\"personal\",\"language\":\"en\"}","Bearer client-token").Code!=403{t.Fatal("non-allowlisted user accepted")}
	s.enabled=false
	if call("{}","Bearer client-token").Code!=503{t.Fatal("disabled gateway called")}
}

func TestIntelligenceRejectsHallucinatedIntent(t *testing.T) {
	upstream:=httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter,r *http.Request){
		_,_=io.WriteString(w,"{\"candidates\":[{\"finishReason\":\"STOP\",\"content\":{\"parts\":[{\"text\":\"{\\\"mode\\\":\\\"PERSONAL\\\",\\\"count\\\":99,\\\"hour\\\":-1,\\\"favoritesOnly\\\":false}\"}]}}]}")
	}))
	defer upstream.Close()
	s:=&intelligenceService{client:newProviderHTTPClient(),endpoint:upstream.URL,key:"test"}
	if _,err:=s.generate(context.Background(),"interpret",intelligenceInput{Cue:"personal",Language:"en",Count:5});err!=errProviderInvalid{t.Fatal("invalid intent accepted",err)}
}

func TestProviderTransportBoundsAndRedirects(t *testing.T) {
	var followed atomic.Bool
	server:=httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter,r *http.Request){
		switch r.URL.Path{
		case "/redirect":http.Redirect(w,r,"/target",302)
		case "/target":followed.Store(true)
		case "/limit":w.WriteHeader(429)
		default:_,_=io.WriteString(w,strings.Repeat("x",1024))
		}
	}))
	defer server.Close()
	var v any
	for _,p:=range []string{"/redirect","/big","/limit"}{
		err:=providerJSON(context.Background(),newProviderHTTPClient(),"GET",server.URL+p,nil,nil,128,&v)
		if err==nil{t.Fatal("invalid response accepted",p)}
		if p=="/limit"&&err!=errProviderLimit{t.Fatal("rate limit not mapped")}
	}
	if followed.Load(){t.Fatal("redirect followed")}
}
