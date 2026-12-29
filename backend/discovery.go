package main

import (
 "context"
 "encoding/json"
 "errors"
 "io"
 "net/http"
 "net/url"
 "os"
 "regexp"
 "strconv"
 "strings"
 "sync"
 "time"
)

type discoveryObject = map[string]any

var discoveryUUID = regexp.MustCompile("^[a-fA-F0-9]{8}-[a-fA-F0-9]{4}-[a-fA-F0-9]{4}-[a-fA-F0-9]{4}-[a-fA-F0-9]{12}$")
var discoveryCountry = regexp.MustCompile("^[A-Za-z]{2}$")
var discoveryGenre = regexp.MustCompile("^[0-9]{1,12}$")
var discoveryDuration = regexp.MustCompile("^PT(?:([0-9]{1,3})H)?(?:([0-9]{1,3})M)?(?:([0-9]{1,3})S)?$")
var discoveryChannel = regexp.MustCompile("^UC[A-Za-z0-9_-]{22}$")

type discoveryCacheEntry struct { value discoveryObject; expires time.Time }
type discoveryService struct {
 client *http.Client
 mbAgent, ticketKey, appleToken, youtubeKey, manifest string
 mu sync.Mutex
 mbNext time.Time
 mbCache map[string]discoveryCacheEntry
 ticketRate, ticketDaily, appleRate, youtubeDaily *ipRateLimiter
}
func dObj(v any) discoveryObject { x,_:=v.(map[string]any); return x }
func dList(v any) []any { x,_:=v.([]any);return x }
func dStr(v any) string { x,_:=v.(string);return x }
func dPath(v any,keys ...string) any { for _,k:=range keys{v=dObj(v)[k]};return v }
func dFirst(v any) any { x:=dList(v);if len(x)>0{return x[0]};return nil }
func dHttps(s string) string {
 u,e:=url.Parse(s);if e!=nil||u.Scheme!="https"||u.Hostname()==""||u.User!=nil{return ""};return s
}
func dText(s string,n int) string { return socialTrim(s,n) }
func dDuration(s string) int {
 m:=discoveryDuration.FindStringSubmatch(s);if m==nil{return 0}
 h,_:=strconv.Atoi(m[1]);min,_:=strconv.Atoi(m[2]);sec,_:=strconv.Atoi(m[3]);return h*3600+min*60+sec
}
func dQuote(s string) string { return "\""+strings.NewReplacer("\\","\\\\","\"","\\\"").Replace(s)+"\"" }
func (s *discoveryService) get(ctx context.Context,base string,q url.Values,auth,agent string)(discoveryObject,error){
 req,e:=http.NewRequestWithContext(ctx,"GET",base+"?"+q.Encode(),nil);if e!=nil{return nil,e}
 req.Header.Set("Accept","application/json")
 if auth!=""{req.Header.Set("Authorization","Bearer "+auth)}
 if agent!=""{req.Header.Set("User-Agent",agent)}
 resp,e:=s.client.Do(req);if e!=nil{return nil,errors.New("provider_unavailable")};defer resp.Body.Close()
 if resp.StatusCode!=200{return nil,errors.New("provider_unavailable")}
 var v discoveryObject
 if json.NewDecoder(io.LimitReader(resp.Body,4<<20)).Decode(&v)!=nil{return nil,errors.New("provider_invalid_response")}
 return v,nil
}
func(s *discoveryService) mb(ctx context.Context,path string,q url.Values)(discoveryObject,error){
 if s.mbAgent==""{return nil,errors.New("musicbrainz_not_configured")}
 key:=path+"?"+q.Encode()
 s.mu.Lock()
 if entry,ok:=s.mbCache[key];ok&&time.Now().Before(entry.expires){s.mu.Unlock();return entry.value,nil}
 if time.Now().Before(s.mbNext){s.mu.Unlock();return nil,errors.New("provider_rate_limit")}
 s.mbNext=time.Now().Add(1100*time.Millisecond);s.mu.Unlock()
 q.Set("fmt","json")
 v,e:=s.get(ctx,"https://musicbrainz.org/ws/2/"+path,q,"",s.mbAgent);if e!=nil{return nil,e}
 s.mu.Lock()
 if len(s.mbCache)>=256 { for k,x:=range s.mbCache{if time.Now().After(x.expires){delete(s.mbCache,k)}} }
 if len(s.mbCache)<256{s.mbCache[key]=discoveryCacheEntry{v,time.Now().Add(10*time.Minute)}}
 s.mu.Unlock()
 return v,nil
}
func dArtistLine(v any) string {
 var b strings.Builder
 for _,a:=range dList(v){b.WriteString(dStr(dPath(a,"name")));b.WriteString(dStr(dPath(a,"joinphrase")))}
 return dText(b.String(),300)
}
func dRecordings(v discoveryObject) []discoveryObject {
 out:=[]discoveryObject{}
 for _,row:=range dList(v["recordings"]){
  id:=dStr(dPath(row,"id"));title:=dStr(dPath(row,"title"))
  if !discoveryUUID.MatchString(id)||title==""{continue}
  out=append(out,discoveryObject{"id":id,"title":title,"artist":dArtistLine(dPath(row,"artist-credit")),
   "date":dStr(dPath(row,"first-release-date")),"detail":dStr(dPath(row,"disambiguation")),
   "url":"https://musicbrainz.org/recording/"+id})
 }
 return out
}
func dRelations(v discoveryObject) []discoveryObject {
 out:=[]discoveryObject{}; seen:=map[string]bool{}
 add:=func(kind,id,name,role string){
  if name==""||role==""||!discoveryUUID.MatchString(id){return}
  switch kind{case "artist","work","recording","release","label","instrument","place":default:return}
  key:=kind+":"+id+":"+role;if seen[key]||len(out)>=80{return};seen[key]=true
  out=append(out,discoveryObject{"name":dText(name,300),"role":dText(role,150),"type":kind,"url":"https://musicbrainz.org/"+kind+"/"+id})
 }
 for _,credit:=range dList(v["artist-credit"]){add("artist",dStr(dPath(credit,"artist","id")),dStr(dPath(credit,"name")),"recording artist")}
 var walk func(any,int)
 walk=func(root any,depth int){if depth>1{return};for _,rel:=range dList(dPath(root,"relations")){
  kind:=dStr(dPath(rel,"target-type"));target:=dPath(rel,kind);name:=dStr(dPath(target,"name"));if name==""{name=dStr(dPath(target,"title"))}
  role:=dStr(dPath(rel,"type"))
  attrs:=[]string{};for _,x:=range dList(dPath(rel,"attributes")){if a:=dStr(x);a!=""{attrs=append(attrs,a)}}
  if len(attrs)>0{role+=" ("+strings.Join(attrs,", ")+")"}
  add(kind,dStr(dPath(target,"id")),name,role)
  if kind=="work"{walk(target,depth+1)}
 }}
 walk(v,0)
 return out
}
func dEvents(v discoveryObject) []discoveryObject {
 out:=[]discoveryObject{}
 for _,event:=range dList(dPath(v,"_embedded","events")){
  id:=dStr(dPath(event,"id"));name:=dStr(dPath(event,"name"));link:=dHttps(dStr(dPath(event,"url")))
  if id==""||name==""||link==""{continue}
  venue:=dFirst(dPath(event,"_embedded","venues"))
  out=append(out,discoveryObject{"id":id,"title":name,"url":link,"date":dStr(dPath(event,"dates","start","localDate")),
   "time":dStr(dPath(event,"dates","start","localTime")),"timezone":dStr(dPath(event,"dates","timezone")),
   "venue":dStr(dPath(venue,"name")),"city":dStr(dPath(venue,"city","name")),
   "country":dStr(dPath(venue,"country","name")),"status":dStr(dPath(event,"dates","status","code"))})
 }
 return out
}
func dCharts(v discoveryObject) []discoveryObject {
 out:=[]discoveryObject{}
 chart:=dFirst(dPath(v,"results","songs"))
 for i,track:=range dList(dPath(chart,"data")){
  attr:=dObj(dPath(track,"attributes"));link:=dHttps(dStr(attr["url"]));name:=dStr(attr["name"])
  if link==""||name==""{continue}
  out=append(out,discoveryObject{"rank":i+1,"id":dStr(dPath(track,"id")),"title":name,"artist":dStr(attr["artistName"]),"url":link})
 }
 return out
}
// A rights-cleared, curator-supplied manifest. Never infer official channels,
// licensed summaries, release dates, or historic chart positions from names.
type discoveryEditorial struct {
 Kind string `json:"kind"`
 ArtistID string `json:"artistId"`
 TrackID string `json:"trackId"`
 Title string `json:"title"`
 Summary string `json:"summary"`
 Source string `json:"source"`
 Date string `json:"date"`
 VideoID string `json:"videoId"`
 ChannelID string `json:"channelId"`
 Vertical bool `json:"vertical"`
}
func(s *discoveryService) editorial(kind,artist,track string)([]discoveryEditorial,error){
 if s.manifest==""{return nil,errors.New("editorial_not_configured")}
 f,e:=os.Open(s.manifest);if e!=nil{return nil,errors.New("editorial_unavailable")};defer f.Close()
 var rows []discoveryEditorial
 if json.NewDecoder(io.LimitReader(f,1<<20)).Decode(&rows)!=nil{return nil,errors.New("editorial_unavailable")}
 out:=[]discoveryEditorial{}
 for _,row:=range rows{
  if row.Kind!=kind||row.Title==""||dHttps(row.Source)==""{continue}
  if artist!=""&&row.ArtistID!=artist{continue}
  if track!=""&&row.TrackID!=track{continue}
  if kind=="upcoming"{date,e:=time.Parse("2006-01-02",row.Date);if e!=nil||date.Add(24*time.Hour).Before(time.Now()){continue}}
  if kind=="clip"&&(!row.Vertical||!socialVideo.MatchString(row.VideoID)||!discoveryChannel.MatchString(row.ChannelID)||row.ArtistID==""){continue}
  row.Title=dText(row.Title,200);row.Summary=dText(row.Summary,600)
  out=append(out,row);if len(out)>=30{break}
 }
 return out,nil
}
func dClips(rows []discoveryEditorial,v discoveryObject) []discoveryObject {
 ids:=map[string]discoveryEditorial{};for _,row:=range rows{ids[row.VideoID]=row}
 out:=[]discoveryObject{}
 for _,video:=range dList(v["items"]){
  id:=dStr(dPath(video,"id"));entry,ok:=ids[id];if !ok{continue}
  duration:=dDuration(dStr(dPath(video,"contentDetails","duration")))
  if duration<1||duration>180||dStr(dPath(video,"snippet","channelId"))!=entry.ChannelID||
   dStr(dPath(video,"status","privacyStatus"))!="public"||dStr(dPath(video,"snippet","liveBroadcastContent"))!="none"{continue}
  name:=dStr(dPath(video,"snippet","title"));if name==""{continue}
  out=append(out,discoveryObject{"id":id,"title":name,"artist":dStr(dPath(video,"snippet","channelTitle")),
   "seconds":duration,"url":"https://www.youtube.com/shorts/"+id,"source":entry.Source})
 }
 return out
}
func registerDiscovery(mux *http.ServeMux){
 s:= &discoveryService{
  client:&http.Client{Timeout:12*time.Second,CheckRedirect:func(*http.Request,[]*http.Request)error{return http.ErrUseLastResponse}},
  mbAgent:strings.TrimSpace(os.Getenv("SORAE_MUSICBRAINZ_USER_AGENT")),
  ticketKey:strings.TrimSpace(os.Getenv("SORAE_TICKETMASTER_KEY")),
  appleToken:strings.TrimSpace(os.Getenv("SORAE_APPLE_MUSIC_TOKEN")),
  youtubeKey:strings.TrimSpace(os.Getenv("SORAE_YOUTUBE_DATA_KEY")),
  manifest:strings.TrimSpace(os.Getenv("SORAE_EDITORIAL_STORE")),
  mbCache:map[string]discoveryCacheEntry{},ticketRate:newIPRateLimiter(time.Second,4,10),ticketDaily:newIPRateLimiter(24*time.Hour,4000,10),
  appleRate:newIPRateLimiter(time.Minute,30,10),youtubeDaily:newIPRateLimiter(24*time.Hour,1000,10),
 }
 limiter:=newIPRateLimiter(time.Minute,40,10000)
 mux.HandleFunc("GET /api/discovery/{kind}",func(w http.ResponseWriter,r *http.Request){
  if !limiter.Allow(clientIP(r)){socialError(w,429,"provider_rate_limit");return}
  s.handle(w,r)
 })
}
func(s *discoveryService) handle(w http.ResponseWriter,r *http.Request){
 q:=r.URL.Query()
 fail:=func(e error){code:=e.Error();status:=502;if strings.HasSuffix(code,"_not_configured"){status=503};if code=="provider_rate_limit"{status=429};socialError(w,status,code)}
 ok:=func(items any,source string){socialJSON(w,200,discoveryObject{"items":items,"source":source})}
 invalid:=func(){socialError(w,400,"invalid_query")}
 switch r.PathValue("kind"){
 case "recordings":
  title,artist:=dText(q.Get("title"),150),dText(q.Get("artist"),150);if title==""||artist==""{invalid();return}
  v,e:=s.mb(r.Context(),"recording",url.Values{"query":{"recording:"+dQuote(title)+" AND artist:"+dQuote(artist)},"limit":{"10"}})
  if e!=nil{fail(e);return};ok(dRecordings(v),"MusicBrainz")
 case "dna":
  id:=q.Get("id");if !discoveryUUID.MatchString(id){invalid();return}
  v,e:=s.mb(r.Context(),"recording/"+id,url.Values{"inc":{"artist-credits+artist-rels+work-rels+work-level-rels"}})
  if e!=nil{fail(e);return};if dStr(v["id"])!=id{fail(errors.New("provider_invalid_response"));return};ok(dRelations(v),"MusicBrainz")
 case "events":
  if s.ticketKey==""{fail(errors.New("ticketmaster_not_configured"));return}
  country:=strings.ToUpper(q.Get("country"));if country!=""&&!discoveryCountry.MatchString(country){invalid();return}
  params:=url.Values{"apikey":{s.ticketKey},"classificationName":{"music"},"sort":{"date,asc"},"size":{"30"},"includeTBA":{"no"},"includeTBD":{"no"}}
  if country!=""{params.Set("countryCode",country)}
  if k:=dText(q.Get("q"),120);k!=""{params.Set("keyword",k)}
  if c:=dText(q.Get("city"),80);c!=""{params.Set("city",c)}
  if !s.ticketRate.Allow("all")||!s.ticketDaily.Allow("all"){fail(errors.New("provider_rate_limit"));return}
  v,e:=s.get(r.Context(),"https://app.ticketmaster.com/discovery/v2/events.json",params,"","")
  if e!=nil{fail(e);return};ok(dEvents(v),"Ticketmaster")
 case "charts","genres":
  if s.appleToken==""{fail(errors.New("apple_music_not_configured"));return}
  region:=strings.ToLower(q.Get("region"));if !discoveryCountry.MatchString(region){invalid();return}
  if !s.appleRate.Allow("all"){fail(errors.New("provider_rate_limit"));return}
  if r.PathValue("kind")=="genres"{
   v,e:=s.get(r.Context(),"https://api.music.apple.com/v1/catalog/"+region+"/genres",url.Values{"limit":{"100"}},s.appleToken,"")
   if e!=nil{fail(e);return}
   rows:=[]discoveryObject{};for _,x:=range dList(v["data"]){id:=dStr(dPath(x,"id"));name:=dStr(dPath(x,"attributes","name"));if discoveryGenre.MatchString(id)&&name!=""{rows=append(rows,discoveryObject{"id":id,"title":name})}}
   ok(rows,"Apple Music");return
  }
  genre:=q.Get("genre");if genre!=""&&!discoveryGenre.MatchString(genre){invalid();return}
  params:=url.Values{"types":{"songs"},"chart":{"most-played"},"limit":{"30"}};if genre!=""{params.Set("genre",genre)}
  v,e:=s.get(r.Context(),"https://api.music.apple.com/v1/catalog/"+region+"/charts",params,s.appleToken,"")
  if e!=nil{fail(e);return};ok(dCharts(v),"Apple Music")
 case "clips","interview","feature","behind","upcoming":
  kind:=r.PathValue("kind");if kind=="clips"{kind="clip"}
  rows,e:=s.editorial(kind,dText(q.Get("artist"),100),dText(q.Get("track"),100));if e!=nil{fail(e);return}
  if kind!="clip"{ok(rows,"Official sources");return}
  if s.youtubeKey==""{fail(errors.New("youtube_not_configured"));return}
  if len(rows)==0{ok([]discoveryObject{},"YouTube");return}
  if !s.youtubeDaily.Allow("all"){fail(errors.New("provider_rate_limit"));return}
  ids:=[]string{};for _,row:=range rows{ids=append(ids,row.VideoID)}
  v,e:=s.get(r.Context(),"https://www.googleapis.com/youtube/v3/videos",url.Values{"key":{s.youtubeKey},
   "id":{strings.Join(ids,",")},"part":{"snippet,contentDetails,status"}},"","")
  if e!=nil{fail(e);return};ok(dClips(rows,v),"YouTube")
 default: socialError(w,404,"unknown_discovery")
 }
}
