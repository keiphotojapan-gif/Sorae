package main

import (
 "crypto/rand"
 "crypto/sha256"
 "encoding/hex"
 "encoding/json"
 "errors"
 "fmt"
 "io"
 "net/http"
 "os"
 "path/filepath"
 "regexp"
 "sort"
 "strings"
 "sync"
 "time"
)

const socialSessionLifetime = 30 * 24 * time.Hour
var socialHandle = regexp.MustCompile("^[a-z0-9_]{3,24}$")
var socialVideo = regexp.MustCompile("^[A-Za-z0-9_-]{11}$")
var socialJam = regexp.MustCompile("^[A-Z0-9]{6}$")

type socialTrack struct {
 ID string `json:"id"`
 Title string `json:"title"`
 Artist string `json:"artist"`
}
type socialProfile struct {
 ID string `json:"id"`
 Handle string `json:"handle"`
 Name string `json:"name"`
 Bio string `json:"bio,omitempty"`
 Avatar string `json:"avatar,omitempty"`
 SharePlaying bool `json:"sharePlaying"`
 ShareTaste bool `json:"shareTaste"`
 Favorites []socialTrack `json:"favorites,omitempty"`
 Song *socialTrack `json:"song,omitempty"`
}
type socialSession struct { User string; Expires int64 }
type socialMessage struct {
 ID string `json:"id"`
 From string `json:"from"`
 To string `json:"to"`
 Text string `json:"text"`
 Kind string `json:"kind"`
 Track *socialTrack `json:"track,omitempty"`
 Ref string `json:"ref,omitempty"`
 At int64 `json:"at"`
}
type socialPlaylist struct {
 ID string `json:"id"`
 Owner string `json:"owner"`
 Title string `json:"title"`
 Members []string `json:"members"`
 Tracks []socialTrack `json:"tracks"`
}
type socialDisk struct {
 Profiles map[string]socialProfile
 Google map[string]string
 Sessions map[string]socialSession
 Follows map[string]map[string]string // requester -> recipient -> pending/approved
 Blocks map[string]map[string]bool
 Messages map[string][]socialMessage
 Playlists map[string]socialPlaylist
}
type socialPresence struct { Track socialTrack; Expires int64 }
type socialIdentity struct { Sub, Name, Avatar string }
type socialServer struct {
 mu sync.Mutex
 path, audience string
 disk socialDisk
 now map[string]socialPresence
 verify func(string) (socialIdentity,error)
}
type socialInput struct {
 Action string `json:"action"`
 Token string `json:"token"`
 Target string `json:"target"`
 Query string `json:"query"`
 Handle string `json:"handle"`
 Name string `json:"name"`
 Bio string `json:"bio"`
 SharePlaying bool `json:"sharePlaying"`
 ShareTaste bool `json:"shareTaste"`
 Favorites []socialTrack `json:"favorites"`
 Track *socialTrack `json:"track"`
 Kind string `json:"kind"`
 Text string `json:"text"`
 Ref string `json:"ref"`
 Title string `json:"title"`
 Members []string `json:"members"`
 Tracks []socialTrack `json:"tracks"`
}
func emptySocialDisk() socialDisk {
 return socialDisk{Profiles:map[string]socialProfile{}, Google:map[string]string{}, Sessions:map[string]socialSession{}, Follows:map[string]map[string]string{}, Blocks:map[string]map[string]bool{}, Messages:map[string][]socialMessage{}, Playlists:map[string]socialPlaylist{}}
}
func newSocialServer(path,audience string,verify func(string)(socialIdentity,error)) (*socialServer,error) {
 if path=="" || audience=="" || verify==nil { return nil,errors.New("social configuration missing") }
 s:= &socialServer{path:path,audience:audience,disk:emptySocialDisk(),now:map[string]socialPresence{},verify:verify}
 f,e:=os.Open(path)
 if os.IsNotExist(e) { if e=s.save();e!=nil{return nil,e};return s,nil }
 if e!=nil{return nil,e};defer f.Close()
 if e=json.NewDecoder(io.LimitReader(f,64<<20)).Decode(&s.disk);e!=nil{return nil,e}
 if s.disk.Profiles==nil||s.disk.Google==nil||s.disk.Sessions==nil||s.disk.Follows==nil||s.disk.Blocks==nil||s.disk.Messages==nil||s.disk.Playlists==nil{return nil,errors.New("invalid social store")}
 return s,nil
}
// Single-instance store, atomic write + fsync; never acknowledge a failed save.
func (s *socialServer) save() error {
 dir:=filepath.Dir(s.path)
 if e:=os.MkdirAll(dir,0700);e!=nil{return e}
 f,e:=os.CreateTemp(dir,".social-");if e!=nil{return e};defer os.Remove(f.Name())
 if e=f.Chmod(0600);e==nil{
  data,err:=json.Marshal(s.disk)
  if err!=nil{e=err}else if len(data)>63<<20{e=errors.New("social store capacity")}else{_,e=f.Write(data)}
 }
 if e==nil{e=f.Sync()};ce:=f.Close();if e==nil{e=ce};if e!=nil{return e}
 return os.Rename(f.Name(),s.path)
}
func socialRandom(n int) (string,error) { b:=make([]byte,n);_,e:=rand.Read(b);return hex.EncodeToString(b),e }
func socialHash(t string) string { h:=sha256.Sum256([]byte(t));return hex.EncodeToString(h[:]) }
func socialTrim(v string,n int) string { v=strings.TrimSpace(v);r:=[]rune(v);if len(r)>n{return string(r[:n])};return v }
func cleanTrack(t socialTrack)(socialTrack,bool){
 t.Title=socialTrim(t.Title,200);t.Artist=socialTrim(t.Artist,120)
 return t,socialVideo.MatchString(t.ID)&&t.Title!=""
}
func cleanTracks(in []socialTrack,max int) []socialTrack{
 out:=[]socialTrack{};seen:=map[string]bool{}
 for _,t:=range in{if x,ok:=cleanTrack(t);ok&&!seen[x.ID]{out=append(out,x);seen[x.ID]=true;if len(out)>=max{break}}}
 return out
}
func (s *socialServer) blocked(a,b string)bool{return s.disk.Blocks[a][b]||s.disk.Blocks[b][a]}
func (s *socialServer) approved(a,b string)bool{return a==b||(!s.blocked(a,b)&&s.disk.Follows[a][b]=="approved")}
func (s *socialServer) mutual(a,b string)bool{return a!=b&&s.approved(a,b)&&s.approved(b,a)}
func socialPair(a,b string)string{if a>b{a,b=b,a};return a+":"+b}
func (s *socialServer) profile(viewer,id string) map[string]any{
 p:=s.disk.Profiles[id]
 if !s.approved(viewer,id){return map[string]any{"id":p.ID,"handle":p.Handle,"name":p.Name,"relation":s.disk.Follows[viewer][id]}}
 if viewer!=id&&!p.ShareTaste{p.Favorites=nil}
 out:=map[string]any{"profile":p,"id":p.ID,"handle":p.Handle,"name":p.Name,"relation":s.disk.Follows[viewer][id],"mutual":s.mutual(viewer,id)}
 if p.SharePlaying {if n,ok:=s.now[id];ok&&n.Expires>time.Now().Unix(){out["playing"]=n.Track}}
 return out
}
func (s *socialServer) canPlaylist(user string,p socialPlaylist)bool{
 if p.Owner==user{return true}
 for _,id:=range p.Members{if id==user&&s.mutual(user,p.Owner){return true}}
 return false
}
func socialJSON(w http.ResponseWriter,status int,v any){w.Header().Set("Content-Type","application/json");w.Header().Set("Cache-Control","no-store");w.WriteHeader(status);_ = json.NewEncoder(w).Encode(v)}
func socialError(w http.ResponseWriter,status int,msg string){socialJSON(w,status,map[string]string{"error":msg})}

func (s *socialServer) config(w http.ResponseWriter,r *http.Request){socialJSON(w,200,map[string]string{"clientId":s.audience})}
func (s *socialServer) handle(w http.ResponseWriter,r *http.Request){
 var in socialInput
 r.Body=http.MaxBytesReader(w,r.Body,64<<10)
 dec:=json.NewDecoder(r.Body);dec.DisallowUnknownFields()
 if dec.Decode(&in)!=nil||dec.Decode(new(any))!=io.EOF{socialError(w,400,"invalid_request");return}
 var identity socialIdentity
 if in.Action=="login"{
  var err error
  identity,err=s.verify(in.Token);if err!=nil||identity.Sub==""{socialError(w,401,"google_verification_failed");return}
 }
 s.mu.Lock();defer s.mu.Unlock()
 // Rollback on a failed mutation; the committed file remains authoritative.
 var before []byte
 snapshot:=func(){if before==nil{before,_=json.Marshal(s.disk)}}
 commit:=func(v any){if err:=s.save();err!=nil{// maps must be replaced, not merged
   fresh:=emptySocialDisk();_ = json.Unmarshal(before,&fresh);s.disk=fresh
   socialError(w,503,"storage_unavailable");return};socialJSON(w,200,v)}
 if in.Action=="login"{
  snapshot()
  id:=s.disk.Google[identity.Sub]
  if id==""{
   if len(s.disk.Profiles)>=5000{socialError(w,503,"capacity");return}
   random,e:=socialRandom(8);if e!=nil{socialError(w,503,"unavailable");return}
   id="s_"+random
   p:=socialProfile{ID:id,Handle:id,Name:socialTrim(identity.Name,60),Avatar:identity.Avatar}
   if p.Name==""{p.Name=p.Handle};s.disk.Profiles[id]=p;s.disk.Google[identity.Sub]=id
  }
  token,e:=socialRandom(32);if e!=nil{socialError(w,503,"unavailable");return}
  for key,val:=range s.disk.Sessions{if val.Expires<=time.Now().Unix(){delete(s.disk.Sessions,key)}}
  if len(s.disk.Sessions)>=20000{socialError(w,503,"capacity");return}
  s.disk.Sessions[socialHash(token)]=socialSession{id,time.Now().Add(socialSessionLifetime).Unix()}
  commit(map[string]any{"token":token,"me":s.disk.Profiles[id]});return
 }
 if !strings.HasPrefix(r.Header.Get("Authorization"),"Bearer "){socialError(w,401,"sign_in_required");return}
 auth:=strings.TrimPrefix(r.Header.Get("Authorization"),"Bearer ")
 session,ok:=s.disk.Sessions[socialHash(auth)]
 if !ok||session.Expires<=time.Now().Unix(){socialError(w,401,"sign_in_required");return}
 me:=session.User;p,ok:=s.disk.Profiles[me];if !ok{socialError(w,401,"sign_in_required");return}
 target,exists:=s.disk.Profiles[in.Target]
 allowed:=exists&&target.ID!=me&&!s.blocked(me,target.ID)
 deny:=func(){socialError(w,403,"not_allowed")}
 result:=func(v any){socialJSON(w,200,v)}
 switch in.Action {
 case "me": result(map[string]any{"me":p})
 case "logout":snapshot();delete(s.disk.Sessions,socialHash(auth));delete(s.now,me);commit(map[string]bool{"ok":true})
 case "delete_account":
  snapshot()
  delete(s.disk.Profiles,me);delete(s.disk.Follows,me);delete(s.disk.Blocks,me);delete(s.now,me)
  for k,v:=range s.disk.Google{if v==me{delete(s.disk.Google,k)}}
  for k,v:=range s.disk.Sessions{if v.User==me{delete(s.disk.Sessions,k)}}
  for _,v:=range s.disk.Follows{delete(v,me)};for _,v:=range s.disk.Blocks{delete(v,me)}
  for k:=range s.disk.Messages{if strings.HasPrefix(k,me+":")||strings.HasSuffix(k,":"+me){delete(s.disk.Messages,k)}}
  for k,v:=range s.disk.Playlists{if v.Owner==me{delete(s.disk.Playlists,k)}else{m:=[]string{};for _,id:=range v.Members{if id!=me{m=append(m,id)}};v.Members=m;s.disk.Playlists[k]=v}}
  commit(map[string]bool{"ok":true})
 case "update":
  handle:=strings.ToLower(strings.TrimSpace(in.Handle));name:=socialTrim(in.Name,60)
  if !socialHandle.MatchString(handle)||name==""||(strings.HasPrefix(handle,"s_")&&handle!=me){socialError(w,400,"invalid_profile");return}
  for id,v:=range s.disk.Profiles{if id!=me&&v.Handle==handle{socialError(w,409,"handle_taken");return}}
  if in.Track!=nil{t,valid:=cleanTrack(*in.Track);if !valid{socialError(w,400,"invalid_track");return};p.Song=&t}else{p.Song=nil}
  p.Handle=handle;p.Name=name;p.Bio=socialTrim(in.Bio,280);p.SharePlaying=in.SharePlaying;p.ShareTaste=in.ShareTaste
  p.Favorites=cleanTracks(in.Favorites,40)
  snapshot();s.disk.Profiles[me]=p;if !p.SharePlaying{delete(s.now,me)};commit(map[string]any{"me":p})
 case "search":
  q:=strings.ToLower(strings.TrimPrefix(socialTrim(in.Query,60),"@"))
  out:=[]map[string]any{}
  if len([]rune(q))>=2{
   ids:=[]string{};for id,v:=range s.disk.Profiles{if id!=me&&!s.blocked(me,id)&&(strings.Contains(v.Handle,q)||strings.Contains(strings.ToLower(v.Name),q)||id==q){ids=append(ids,id)}}
   sort.Strings(ids);for _,id:=range ids{out=append(out,s.profile(me,id));if len(out)>=40{break}}
  };result(map[string]any{"people":out})
 case "profile":if !allowed&&in.Target!=me{deny();return};result(s.profile(me,in.Target))
 case "follow","unfollow","approve","reject","block","unblock":
  if !exists||target.ID==me{deny();return}
  if in.Action!="block"&&in.Action!="unblock"&&!allowed{deny();return}
  snapshot()
  if s.disk.Follows[me]==nil{s.disk.Follows[me]=map[string]string{}}
  if s.disk.Follows[target.ID]==nil{s.disk.Follows[target.ID]=map[string]string{}}
  if s.disk.Blocks[me]==nil{s.disk.Blocks[me]=map[string]bool{}}
  switch in.Action{
   case "follow":if s.disk.Follows[me][target.ID]==""{if len(s.disk.Follows[me])>=500{socialError(w,409,"follow_limit");return};s.disk.Follows[me][target.ID]="pending"}
   case "unfollow":delete(s.disk.Follows[me],target.ID)
   case "approve":if s.disk.Follows[target.ID][me]!="pending"{deny();return};s.disk.Follows[target.ID][me]="approved"
   case "reject":delete(s.disk.Follows[target.ID],me)
   case "block":s.disk.Blocks[me][target.ID]=true;delete(s.disk.Follows[me],target.ID);delete(s.disk.Follows[target.ID],me)
   case "unblock":delete(s.disk.Blocks[me],target.ID)
  };commit(map[string]bool{"ok":true})
 case "feed":
  people:=[]map[string]any{};requests:=[]map[string]any{};blocked:=[]map[string]any{};lists:=[]socialPlaylist{}
  for id,v:=range s.disk.Profiles{if id==me{continue};if s.disk.Blocks[me][id]{blocked=append(blocked,map[string]any{"id":id,"name":v.Name,"handle":v.Handle});continue};if s.blocked(me,id){continue}
   if s.disk.Follows[me][id]!=""||s.disk.Follows[id][me]=="approved"{people=append(people,s.profile(me,id))}
   if s.disk.Follows[id][me]=="pending"{requests=append(requests,map[string]any{"id":id,"name":v.Name,"handle":v.Handle})}
  }
  sort.Slice(people,func(i,j int)bool{return people[i]["id"].(string)<people[j]["id"].(string)})
  for _,v:=range s.disk.Playlists{if s.canPlaylist(me,v){lists=append(lists,v)}}
  sort.Slice(lists,func(i,j int)bool{return lists[i].ID<lists[j].ID})
  result(map[string]any{"me":p,"people":people,"requests":requests,"blocked":blocked,"playlists":lists})
 case "presence":
  if in.Track==nil{delete(s.now,me);result(map[string]bool{"ok":true});return}
  t,valid:=cleanTrack(*in.Track);if !p.SharePlaying||!valid{deny();return}
  s.now[me]=socialPresence{t,time.Now().Add(65*time.Second).Unix()};result(map[string]bool{"ok":true})
 case "messages","send":
  if !allowed||!s.mutual(me,target.ID){deny();return};key:=socialPair(me,target.ID)
  if in.Action=="messages"{msgs:=s.disk.Messages[key];if len(msgs)>100{msgs=msgs[len(msgs)-100:]};if msgs==nil{msgs=[]socialMessage{}};result(map[string]any{"messages":msgs});return}
  msg:=socialMessage{From:me,To:target.ID,Text:socialTrim(in.Text,1000),Kind:in.Kind,At:time.Now().UnixMilli()}
  if len(s.disk.Messages[key])>=1000||len(s.disk.Messages)>=5000&&s.disk.Messages[key]==nil{socialError(w,409,"message_limit");return}
  switch in.Kind{
   case "text","replay":if msg.Text==""{socialError(w,400,"empty_message");return}
   case "track":if in.Track==nil{socialError(w,400,"invalid_track");return};t,valid:=cleanTrack(*in.Track);if !valid{socialError(w,400,"invalid_track");return};msg.Track=&t
   case "jam":if !socialJam.MatchString(in.Ref){socialError(w,400,"invalid_invite");return};msg.Ref=in.Ref
   case "playlist":list,ok:=s.disk.Playlists[in.Ref];if !ok||!s.canPlaylist(me,list)||!s.canPlaylist(target.ID,list){deny();return};msg.Ref=list.ID
   default:socialError(w,400,"invalid_kind");return
  };id,e:=socialRandom(12);if e!=nil{socialError(w,503,"unavailable");return};msg.ID=id;snapshot();s.disk.Messages[key]=append(s.disk.Messages[key],msg);commit(map[string]any{"message":msg})
 case "blend":
  if !allowed||!s.mutual(me,target.ID)||!p.ShareTaste||!target.ShareTaste{deny();return}
  seen:=map[string]bool{};common:=0;for _,t:=range p.Favorites{seen[t.ID]=true};for _,t:=range target.Favorites{if seen[t.ID]{common++}}
  total:=len(p.Favorites)+len(target.Favorites)-common
  var score *int;if total>0{v:=100*common/total;score=&v}
  mixed:=[]socialTrack{};for i:=0;i<len(p.Favorites)||i<len(target.Favorites);i++{if i<len(p.Favorites){mixed=append(mixed,p.Favorites[i])};if i<len(target.Favorites){mixed=append(mixed,target.Favorites[i])}}
  result(map[string]any{"score":score,"tracks":cleanTracks(mixed,80)})
 case "create_playlist":
  title:=socialTrim(in.Title,100);if title==""||len(in.Members)==0||len(in.Members)>7||len(s.disk.Playlists)>=5000{socialError(w,400,"invalid_playlist");return}
  members:=[]string{};seen:=map[string]bool{}
  for _,id:=range in.Members{if !s.mutual(me,id){deny();return};if !seen[id]{members=append(members,id);seen[id]=true}}
  id,e:=socialRandom(12);if e!=nil{socialError(w,503,"unavailable");return}
  list:=socialPlaylist{ID:id,Owner:me,Title:title,Members:members,Tracks:cleanTracks(in.Tracks,200)}
  snapshot();s.disk.Playlists[id]=list;commit(map[string]any{"playlist":list})
 case "playlist","append","remove","delete_playlist":
  list,ok:=s.disk.Playlists[in.Ref];if !ok||!s.canPlaylist(me,list){deny();return}
  if in.Action=="playlist"{result(map[string]any{"playlist":list});return}
  snapshot()
  if in.Action=="delete_playlist"{if list.Owner!=me{deny();return};delete(s.disk.Playlists,list.ID);commit(map[string]bool{"ok":true});return}
  if in.Action=="append"{list.Tracks=cleanTracks(append(list.Tracks,in.Tracks...),200)}else{tracks:=[]socialTrack{};for _,t:=range list.Tracks{if t.ID!=in.Target{tracks=append(tracks,t)}};list.Tracks=tracks}
  s.disk.Playlists[list.ID]=list;commit(map[string]any{"playlist":list})
 default:socialError(w,400,"unknown_action")
 }
}

// Reuse the existing expiring session and profile checks for private API calls.
func (s *socialServer) authenticatedUser(r *http.Request) string {
 auth:=strings.TrimPrefix(r.Header.Get("Authorization"),"Bearer ")
 if !strings.HasPrefix(r.Header.Get("Authorization"),"Bearer ")||len(auth)!=64{return ""}
 s.mu.Lock();defer s.mu.Unlock()
 session,ok:=s.disk.Sessions[socialHash(auth)]
 if !ok||session.Expires<=time.Now().Unix(){return ""}
 if _,ok=s.disk.Profiles[session.User];!ok{return ""}
 return session.User
}
func registerSocial(mux *http.ServeMux) *socialServer {
 audience:=strings.TrimSpace(os.Getenv("SORAE_GOOGLE_CLIENT_ID"))
 path:=strings.TrimSpace(os.Getenv("SORAE_SOCIAL_STORE"))
 unavailable:=func(w http.ResponseWriter,r *http.Request){socialError(w,503,"social_not_configured")}
 if audience==""||path==""{mux.HandleFunc("GET /api/social/config",unavailable);mux.HandleFunc("POST /api/social",unavailable);return nil}
 verifier:=newSocialGoogleVerifier(audience)
 s,e:=newSocialServer(path,audience,verifier.verify)
 if e!=nil{fmt.Fprintln(os.Stderr,"social store unavailable:",e);mux.HandleFunc("GET /api/social/config",unavailable);mux.HandleFunc("POST /api/social",unavailable);return nil}
 limiter:=newIPRateLimiter(time.Minute,180,10000);loginLimiter:=newIPRateLimiter(time.Minute,12,10000)
 mux.HandleFunc("GET /api/social/config",s.config)
 mux.HandleFunc("POST /api/social",func(w http.ResponseWriter,r *http.Request){
  ip:=clientIP(r);if !limiter.Allow(ip)||(r.Header.Get("Authorization")==""&&!loginLimiter.Allow(ip)){socialError(w,429,"rate_limit");return};s.handle(w,r)
 })
 return s
}
