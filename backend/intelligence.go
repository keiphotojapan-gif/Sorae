package main

import (
	"context"
	"encoding/json"
	"errors"
	"io"
	"net/http"
	"os"
	"path/filepath"
	"strconv"
	"strings"
	"sync"
	"time"
	"unicode"
	"unicode/utf8"
)

const geminiModel = "gemini-3.1-flash-lite"
const geminiEndpoint = "https://generativelanguage.googleapis.com/v1beta/models/" + geminiModel + ":generateContent"

// No free text, history, device IDs, track metadata, user identifiers or
// credentials are accepted as model inputs. This is Phase 1, not the future
// natural-language catalog search.
type intelligenceInput struct {
	Cue string `json:"cue"`
	Language string `json:"language"`
	Count int `json:"count,omitempty"`
}

var intelligenceCues = map[string]string{
	"personal":"general music mix",
	"morning":"morning music mix",
	"afternoon":"afternoon music mix",
	"evening":"evening music mix",
	"night":"late night music mix",
	"favorites":"favorite music mix",
	"unplayed":"music discovery mix",
	"recent":"recently added music mix",
}

type intelligenceIntent struct {
	Mode string `json:"mode"`
	Count int `json:"count"`
	Hour int `json:"hour"`
	FavoritesOnly bool `json:"favoritesOnly"`
}

func expectedIntent(in intelligenceInput) intelligenceIntent {
	v := intelligenceIntent{Mode:"PERSONAL", Count:in.Count, Hour:-1}
	switch in.Cue {
	case "morning": v.Mode="TIME_MIX";v.Hour=6
	case "afternoon":v.Mode="TIME_MIX";v.Hour=12
	case "evening":v.Mode="TIME_MIX";v.Hour=18
	case "night":v.Mode="TIME_MIX";v.Hour=0
	case "favorites":v.FavoritesOnly=true
	case "unplayed":v.Mode="UNPLAYED"
	case "recent":v.Mode="RECENTLY_ADDED"
	}
	return v
}

// Persist reservations BEFORE contacting Google. A process restart cannot
// replenish the rolling 24-hour budget. A missing store is initialized; an
// invalid or unwritable store fails closed. Single-instance deployment only.
type intelligenceBudget struct {
	mu sync.Mutex
	path string
	max int
}

func (b *intelligenceBudget) reserve(now time.Time) error {
	b.mu.Lock()
	defer b.mu.Unlock()
	if b.path=="" || b.max<1 { return errors.New("quota_store_unavailable") }
	var calls []int64
	raw,err:=os.ReadFile(b.path)
	if err==nil {
		if len(raw)>64<<10 || json.Unmarshal(raw,&calls)!=nil || calls==nil { return errors.New("quota_store_unavailable") }
	} else if !os.IsNotExist(err) { return errors.New("quota_store_unavailable") }
	kept:=make([]int64,0,len(calls)+1)
	for _,stamp:=range calls {
		if stamp>now.Unix()+60 { return errors.New("quota_store_unavailable") }
		if stamp>now.Add(-24*time.Hour).Unix() { kept=append(kept,stamp) }
	}
	if len(kept)>=b.max { return errProviderLimit }
	kept=append(kept,now.Unix())
	data,err:=json.Marshal(kept)
	if err!=nil {return errors.New("quota_store_unavailable")}
	dir:=filepath.Dir(b.path)
	if os.MkdirAll(dir,0700)!=nil { return errors.New("quota_store_unavailable") }
	f,err:=os.CreateTemp(dir,".gemini-quota-")
	if err!=nil {return errors.New("quota_store_unavailable")}
	defer os.Remove(f.Name())
	_,writeErr:=f.Write(data)
	if writeErr==nil {writeErr=f.Sync()}
	closeErr:=f.Close()
	if writeErr!=nil || closeErr!=nil || os.Rename(f.Name(),b.path)!=nil {return errors.New("quota_store_unavailable")}
	// Sync the directory entry too, so a successful reservation survives restart.
	d,err:=os.Open(dir)
	if err!=nil {return errors.New("quota_store_unavailable")}
	err=d.Sync()
	_ = d.Close()
	if err!=nil {return errors.New("quota_store_unavailable")}
	return nil
}

type intelligenceCached struct { value any; expires time.Time }
type intelligenceService struct {
	client *http.Client
	endpoint, key string
	enabled bool
	auth func(*http.Request) string
	allowed map[string]bool
	budget *intelligenceBudget
	global, perUser, perIP *ipRateLimiter
	mu sync.Mutex
	cache map[string]intelligenceCached
	inFlight chan struct{}
}

func intelligenceLimit(raw string, fallback, max int) int {
	if raw=="" {return fallback}
	n,e:=strconv.Atoi(raw)
	if e!=nil || n<1 || n>max {return 0}
	return n
}

func newIntelligenceService(auth func(*http.Request) string) *intelligenceService {
	key:=strings.TrimSpace(os.Getenv("GEMINI_API_KEY"))
	// An operator must verify the project is Free Tier with billing disabled.
	// The API key itself does not disclose the billing tier.
	daily:=intelligenceLimit(os.Getenv("SORAE_GEMINI_DAILY_LIMIT"),20,100)
	path:=strings.TrimSpace(os.Getenv("SORAE_GEMINI_QUOTA_FILE"))
	allowed:=map[string]bool{}
	for _,id:=range strings.Split(os.Getenv("SORAE_GEMINI_ALLOWED_USERS"),","){
		if id=strings.TrimSpace(id);id!="" {allowed[id]=true}
	}
	enabled:=key!="" && daily>0 && path!="" && len(allowed)>0 && auth!=nil &&
		os.Getenv("SORAE_GEMINI_ENABLED")=="true" &&
		os.Getenv("SORAE_GEMINI_FREE_TIER_CONFIRMED")=="true"
	return &intelligenceService{
		client:newProviderHTTPClient(),endpoint:geminiEndpoint,key:key,enabled:enabled,auth:auth,allowed:allowed,
		budget:&intelligenceBudget{path:path,max:daily},
		global:newIPRateLimiter(time.Minute,3,1),
		perUser:newIPRateLimiter(time.Minute,4,5000),perIP:newIPRateLimiter(time.Minute,8,10000),
		cache:map[string]intelligenceCached{},inFlight:make(chan struct{},1),
	}
}

func (s *intelligenceService) lookup(key string) (any,bool) {
	s.mu.Lock();defer s.mu.Unlock()
	x,ok:=s.cache[key]
	if ok && time.Now().Before(x.expires) {return x.value,true}
	delete(s.cache,key)
	return nil,false
}
func(s *intelligenceService) save(key string,value any) {
	s.mu.Lock();defer s.mu.Unlock()
	if len(s.cache)>=64 {
		for k,v:=range s.cache{if time.Now().After(v.expires){delete(s.cache,k)}}
	}
	if len(s.cache)<64 {s.cache[key]=intelligenceCached{value,time.Now().Add(time.Hour)}}
}

func (s *intelligenceService) generate(ctx context.Context, kind string,in intelligenceInput)(any,error) {
	// Convert only predefined vocabulary to provider-side text. No auth or
	// client headers are forwarded. Do not enable search, tools or paid services.
	cue:=intelligenceCues[in.Cue]
	var prompt string
	if kind=="dj" {
		language:="English"
		if in.Language=="ja"{language="Japanese"}
		prompt="Write one short, welcoming radio DJ sentence in "+language+" for a "+cue+". No song names, artist names, facts, claims, URLs or personal details. Return JSON with only the key intro."
	} else {
		prompt="Interpret this predefined music selection: "+cue+". Count: "+strconv.Itoa(in.Count)+". Return JSON with only mode (PERSONAL, TIME_MIX, UNPLAYED, RECENTLY_ADDED), count, hour (-1 if no override; morning 6, afternoon 12, evening 18, late night 0), and favoritesOnly."
	}
	body:=map[string]any{
		"contents":[]any{map[string]any{"role":"user","parts":[]any{map[string]string{"text":prompt}}}},
		"generationConfig":map[string]any{"responseMimeType":"application/json","maxOutputTokens":256,"temperature":0.2,"thinkingConfig":map[string]string{"thinkingLevel":"minimal"}},
	}
	var out struct {
		Candidates []struct {
			FinishReason string
			Content struct { Parts []struct { Text string; Thought bool } }
		}
	}
	err:=providerJSON(ctx,s.client,"POST",s.endpoint,body,map[string]string{"x-goog-api-key":s.key},128<<10,&out)
	if err!=nil{return nil,err}
	if len(out.Candidates)!=1 || out.Candidates[0].FinishReason!="STOP" {return nil,errProviderInvalid}
	var text strings.Builder
	for _,p:=range out.Candidates[0].Content.Parts {if !p.Thought{text.WriteString(p.Text)}}
	if text.Len()>2048{return nil,errProviderInvalid}
	dec:=json.NewDecoder(strings.NewReader(text.String()))
	dec.DisallowUnknownFields()
	if kind=="dj" {
		var v struct{Intro string `json:"intro"`}
		if dec.Decode(&v)!=nil || dec.Decode(new(any))!=io.EOF{return nil,errProviderInvalid}
		v.Intro=strings.TrimSpace(v.Intro)
		if utf8.RuneCountInString(v.Intro)<4 || utf8.RuneCountInString(v.Intro)>160 || strings.ContainsAny(v.Intro,"<>[]{}") ||
			strings.Contains(strings.ToLower(v.Intro),"http") || strings.IndexFunc(v.Intro,unicode.IsControl)>=0{return nil,errProviderInvalid}
		return map[string]any{"intro":v.Intro,"source":"gemini"},nil
	}
	// Restrict the model output to the exact supported preset. Never allow an
	// invented track identifier or free-form SQL/search expression through.
	var intent intelligenceIntent
	if dec.Decode(&intent)!=nil || dec.Decode(new(any))!=io.EOF || intent!=expectedIntent(in){return nil,errProviderInvalid}
	return map[string]any{"intent":intent,"source":"gemini"},nil
}

func(s *intelligenceService) handle(kind string,w http.ResponseWriter,r *http.Request) {
	if !s.enabled {socialError(w,503,"gemini_not_configured");return}
	user:=s.auth(r)
	if user=="" {socialError(w,401,"sign_in_required");return}
	if !s.allowed[user] {socialError(w,403,"gemini_not_allowed");return}
	if !s.perUser.Allow(user)||!s.perIP.Allow(clientIP(r)){socialError(w,429,"provider_rate_limit");return}
	var in intelligenceInput
	r.Body=http.MaxBytesReader(w,r.Body,1024)
	dec:=json.NewDecoder(r.Body);dec.DisallowUnknownFields()
	if dec.Decode(&in)!=nil||dec.Decode(new(any))!=io.EOF||intelligenceCues[in.Cue]==""||
		(in.Language!="ja"&&in.Language!="en")||
		(kind=="dj"&&in.Count!=0)||(kind=="interpret"&&(in.Count<1||in.Count>50)){
		socialError(w,400,"invalid_request");return
	}
	key:=kind+":"+in.Cue+":"+in.Language+":"+strconv.Itoa(in.Count)
	if value,ok:=s.lookup(key);ok {socialJSON(w,200,value);return}
	select {case s.inFlight<-struct{}{}:defer func(){<-s.inFlight}();default:socialError(w,429,"provider_rate_limit");return}
	if value,ok:=s.lookup(key);ok {socialJSON(w,200,value);return}
	if !s.global.Allow("all"){socialError(w,429,"provider_rate_limit");return}
	if err:=s.budget.reserve(time.Now());err!=nil {
		if errors.Is(err,errProviderLimit){socialError(w,429,"provider_rate_limit")}else{socialError(w,503,"quota_store_unavailable")}
		return
	}
	value,err:=s.generate(r.Context(),kind,in)
	if err!=nil {
		if errors.Is(err,errProviderLimit){socialError(w,429,"provider_rate_limit")}else{socialError(w,502,err.Error())}
		return
	}
	s.save(key,value);socialJSON(w,200,value)
}

func registerIntelligence(mux *http.ServeMux,social *socialServer) {
	var auth func(*http.Request)string
	if social!=nil {auth=social.authenticatedUser}
	s:=newIntelligenceService(auth)
	mux.HandleFunc("POST /api/intelligence/dj",func(w http.ResponseWriter,r *http.Request){s.handle("dj",w,r)})
	mux.HandleFunc("POST /api/intelligence/interpret",func(w http.ResponseWriter,r *http.Request){s.handle("interpret",w,r)})
	// Configuration is not a live provider health check. Never expose keys,
	// account IDs, remaining budget, store paths or other server secrets.
	mux.HandleFunc("GET /api/providers/status",func(w http.ResponseWriter,r *http.Request){
		configured:=func(name string)bool{return strings.TrimSpace(os.Getenv(name))!=""}
		socialJSON(w,200,map[string]any{"version":1,"gemini":map[string]any{"configured":s.enabled,"model":geminiModel},
			"musicbrainz":map[string]bool{"configured":configured("SORAE_MUSICBRAINZ_USER_AGENT")},
			"youtube":map[string]bool{"configured":configured("SORAE_YOUTUBE_DATA_KEY")},
			"ticketmaster":map[string]bool{"configured":configured("SORAE_TICKETMASTER_KEY")},
			"appleMusic":map[string]bool{"configured":configured("SORAE_APPLE_MUSIC_TOKEN")},
			"officialSources":map[string]bool{"configured":configured("SORAE_EDITORIAL_STORE")}})
	})
}
