package main

import (
 "crypto"
 "crypto/rsa"
 "crypto/sha256"
 "crypto/x509"
 "encoding/base64"
 "encoding/json"
 "encoding/pem"
 "errors"
 "io"
 "net/http"
 "net/url"
 "strings"
 "sync"
 "time"
)

type socialGoogleVerifier struct {
 audience string
 mu sync.Mutex
 keys map[string]*rsa.PublicKey
 expires time.Time
 client *http.Client
}
func newSocialGoogleVerifier(audience string)*socialGoogleVerifier{
 return &socialGoogleVerifier{audience:audience,client:&http.Client{Timeout:8*time.Second}}
}
func(v *socialGoogleVerifier) key(kid string)(*rsa.PublicKey,error){
 v.mu.Lock();defer v.mu.Unlock()
 if time.Now().Before(v.expires){if k:=v.keys[kid];k!=nil{return k,nil};return nil,errors.New("unknown signing key")}
 resp,e:=v.client.Get("https://www.googleapis.com/oauth2/v1/certs");if e!=nil{return nil,e};defer resp.Body.Close()
 if resp.StatusCode!=200{return nil,errors.New("google certs unavailable")}
 var certificates map[string]string
 if e=json.NewDecoder(io.LimitReader(resp.Body,1<<20)).Decode(&certificates);e!=nil{return nil,e}
 keys:=map[string]*rsa.PublicKey{}
 for id,p:=range certificates{block,_:=pem.Decode([]byte(p));if block==nil{continue};cert,e:=x509.ParseCertificate(block.Bytes);if e==nil{if k,ok:=cert.PublicKey.(*rsa.PublicKey);ok{keys[id]=k}}}
 v.keys=keys;v.expires=time.Now().Add(15*time.Minute)
 if k:=keys[kid];k!=nil{return k,nil};return nil,errors.New("unknown signing key")
}
func(v *socialGoogleVerifier) verify(raw string)(socialIdentity,error){
 invalid:=errors.New("invalid Google identity")
 if len(raw)>16000{return socialIdentity{},invalid}
 parts:=strings.Split(raw,".");if len(parts)!=3{return socialIdentity{},invalid}
 decode:=base64.RawURLEncoding.DecodeString
 h,e:=decode(parts[0]);if e!=nil{return socialIdentity{},invalid}
 var header struct{ Alg string `json:"alg"`; Kid string `json:"kid"` }
 if json.Unmarshal(h,&header)!=nil||header.Alg!="RS256"||header.Kid==""{return socialIdentity{},invalid}
 data,e:=decode(parts[1]);if e!=nil{return socialIdentity{},invalid}
 var claim struct{ Iss string `json:"iss"`; Aud string `json:"aud"`; Sub string `json:"sub"`; Exp int64 `json:"exp"`; Iat int64 `json:"iat"`; Name string `json:"name"`; Picture string `json:"picture"` }
 now:=time.Now().Unix()
 if json.Unmarshal(data,&claim)!=nil||(claim.Iss!="accounts.google.com"&&claim.Iss!="https://accounts.google.com")||claim.Aud!=v.audience||claim.Sub==""||claim.Exp<=now||claim.Iat>now+60||claim.Iat<now-7200{return socialIdentity{},invalid}
 key,e:=v.key(header.Kid);if e!=nil{return socialIdentity{},e}
 sig,e:=decode(parts[2]);if e!=nil{return socialIdentity{},invalid}
 sum:=sha256.Sum256([]byte(parts[0]+"."+parts[1]))
 if rsa.VerifyPKCS1v15(key,crypto.SHA256,sum[:],sig)!=nil{return socialIdentity{},invalid}
 avatar:=""
 if u,e:=url.Parse(claim.Picture);e==nil&&u.Scheme=="https"&&u.User==nil&&strings.HasSuffix(u.Hostname(),".googleusercontent.com"){avatar=claim.Picture}
 return socialIdentity{claim.Sub,claim.Name,avatar},nil
}
