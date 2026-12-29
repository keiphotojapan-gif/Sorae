package main
import (
 "bytes"
 "crypto"
 "crypto/rand"
 "crypto/rsa"
 "crypto/sha256"
 "encoding/base64"
 "encoding/json"
 "net/http/httptest"
 "path/filepath"
 "testing"
 "time"
)
func socialCall(t *testing.T,s *socialServer,token string,in socialInput,want int) map[string]any {
 t.Helper()
 body,e:=json.Marshal(in);if e!=nil{t.Fatal(e)}
 req:=httptest.NewRequest("POST","/api/social",bytes.NewReader(body))
 if token!=""{req.Header.Set("Authorization","Bearer "+token)}
 w:=httptest.NewRecorder();s.handle(w,req)
 if w.Code!=want{t.Fatalf("%s: got %d, want %d: %s",in.Action,w.Code,want,w.Body.String())}
 var out map[string]any
 if e=json.Unmarshal(w.Body.Bytes(),&out);e!=nil{t.Fatal(e)}
 return out
}
func TestSocialPrivacyPersistenceAndCollaboration(t *testing.T){
 path:=filepath.Join(t.TempDir(),"social.json")
 verify:=func(token string)(socialIdentity,error){return socialIdentity{Sub:token,Name:token},nil}
 s,e:=newSocialServer(path,"test",verify);if e!=nil{t.Fatal(e)}
 login:=func(name string)(string,string){v:=socialCall(t,s,"",socialInput{Action:"login",Token:name},200);return v["token"].(string),v["me"].(map[string]any)["id"].(string)}
 a,aid:=login("alice");b,bid:=login("bob");c,_:=login("charlie")
 track:=socialTrack{ID:"abcdefghijk",Title:"Song",Artist:"Artist"}
 other:=socialTrack{ID:"ABCDEFGHIJK",Title:"Other",Artist:"Artist"}
 socialCall(t,s,"",socialInput{Action:"feed"},401)
 socialCall(t,s,a,socialInput{Action:"update",Handle:"alice",Name:"Alice",Bio:"private",SharePlaying:true,ShareTaste:true,Favorites:[]socialTrack{track,track},Track:&track},200)
 socialCall(t,s,b,socialInput{Action:"update",Handle:"bob",Name:"Bob",ShareTaste:true,Favorites:[]socialTrack{track,other}},200)
 socialCall(t,s,c,socialInput{Action:"update",Handle:"alice",Name:"Charlie"},409)
 socialCall(t,s,a,socialInput{Action:"presence",Track:&track},200)
 socialCall(t,s,b,socialInput{Action:"presence",Track:&track},403)
 v:=socialCall(t,s,c,socialInput{Action:"profile",Target:aid},200)
 if v["profile"]!=nil||v["playing"]!=nil{t.Fatal("private profile leaked")}
 socialCall(t,s,b,socialInput{Action:"follow",Target:aid},200)
 socialCall(t,s,c,socialInput{Action:"approve",Target:bid},403)
 v=socialCall(t,s,b,socialInput{Action:"profile",Target:aid},200)
 if v["profile"]!=nil{t.Fatal("pending follow leaked profile")}
 socialCall(t,s,a,socialInput{Action:"approve",Target:bid},200)
 v=socialCall(t,s,b,socialInput{Action:"profile",Target:aid},200)
 if v["playing"]==nil||v["profile"]==nil{t.Fatal("approved follower missing opted-in fields")}
 socialCall(t,s,b,socialInput{Action:"send",Target:aid,Kind:"text",Text:"hello"},403)
 socialCall(t,s,a,socialInput{Action:"follow",Target:bid},200)
 socialCall(t,s,b,socialInput{Action:"approve",Target:aid},200)
 socialCall(t,s,b,socialInput{Action:"send",Target:aid,Kind:"text",Text:"hello"},200)
 socialCall(t,s,a,socialInput{Action:"send",Target:bid,Kind:"track",Track:&track,Text:"Listen"},200)
 socialCall(t,s,a,socialInput{Action:"send",Target:bid,Kind:"replay",Text:"39 minutes"},200)
 socialCall(t,s,a,socialInput{Action:"send",Target:bid,Kind:"jam",Ref:"ABC123"},200)
 v=socialCall(t,s,a,socialInput{Action:"blend",Target:bid},200)
 if v["score"]!=float64(50)||len(v["tracks"].([]any))!=2{t.Fatalf("unexpected blend: %v",v)}
 v=socialCall(t,s,a,socialInput{Action:"create_playlist",Title:"Together",Members:[]string{bid},Tracks:[]socialTrack{track}},200)
 list:=v["playlist"].(map[string]any)["id"].(string)
 socialCall(t,s,b,socialInput{Action:"append",Ref:list,Tracks:[]socialTrack{other}},200)
 socialCall(t,s,c,socialInput{Action:"playlist",Ref:list},403)
 socialCall(t,s,a,socialInput{Action:"send",Target:bid,Kind:"playlist",Ref:list},200)
 s,e=newSocialServer(path,"test",verify);if e!=nil{t.Fatal(e)}
 v=socialCall(t,s,b,socialInput{Action:"messages",Target:aid},200)
 if len(v["messages"].([]any))!=5{t.Fatal("messages not persisted")}
 v=socialCall(t,s,b,socialInput{Action:"playlist",Ref:list},200)
 if len(v["playlist"].(map[string]any)["tracks"].([]any))!=2{t.Fatal("playlist not persisted")}
 v=socialCall(t,s,b,socialInput{Action:"profile",Target:aid},200)
 if v["playing"]!=nil{t.Fatal("presence should expire on restart")}
 socialCall(t,s,a,socialInput{Action:"block",Target:bid},200)
 socialCall(t,s,b,socialInput{Action:"profile",Target:aid},403)
 socialCall(t,s,b,socialInput{Action:"messages",Target:aid},403)
 socialCall(t,s,b,socialInput{Action:"append",Ref:list,Tracks:[]socialTrack{track}},403)
 socialCall(t,s,c,socialInput{Action:"delete_account"},200)
 socialCall(t,s,c,socialInput{Action:"me"},401)
 socialCall(t,s,a,socialInput{Action:"logout"},200)
 socialCall(t,s,a,socialInput{Action:"me"},401)
}
func TestSocialGoogleSignatureAndAudience(t *testing.T){
 key,e:=rsa.GenerateKey(rand.Reader,2048);if e!=nil{t.Fatal(e)}
 v:=newSocialGoogleVerifier("test-client")
 v.keys=map[string]*rsa.PublicKey{"test":&key.PublicKey};v.expires=time.Now().Add(time.Hour)
 encode:=func(v any)string{b,_:=json.Marshal(v);return base64.RawURLEncoding.EncodeToString(b)}
 claims:=map[string]any{"iss":"https://accounts.google.com","aud":"test-client","sub":"google-sub","exp":time.Now().Add(time.Hour).Unix(),"iat":time.Now().Unix(),"name":"Listener"}
 sign:=func()string{
  part:=encode(map[string]string{"alg":"RS256","kid":"test"})+"."+encode(claims)
  sum:=sha256.Sum256([]byte(part));sig,e:=rsa.SignPKCS1v15(rand.Reader,key,crypto.SHA256,sum[:]);if e!=nil{t.Fatal(e)}
  return part+"."+base64.RawURLEncoding.EncodeToString(sig)
 }
 good:=sign();if identity,e:=v.verify(good);e!=nil||identity.Sub!="google-sub"{t.Fatalf("valid token refused: %v",e)}
 claims["aud"]="wrong-client";if _,e=v.verify(sign());e==nil{t.Fatal("wrong audience accepted")}
 claims["aud"]="test-client";claims["exp"]=time.Now().Add(-time.Minute).Unix()
 if _,e=v.verify(sign());e==nil{t.Fatal("expired token accepted")}
 if _,e=v.verify(good+"A");e==nil{t.Fatal("bad signature accepted")}
}
