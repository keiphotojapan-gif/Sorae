package main
import (
 "encoding/json"
 "testing"
)
func discoveryFixture(t *testing.T,raw string) discoveryObject{
 t.Helper();var v discoveryObject;if e:=json.Unmarshal([]byte(raw),&v);e!=nil{t.Fatal(e)};return v
}
func TestDiscoveryCreditsAreSourcedAndDeduplicated(t *testing.T){
 v:=discoveryFixture(t,`{"artist-credit":[{"name":"Artist","artist":{"id":"11111111-1111-1111-1111-111111111111"}}],"relations":[{"target-type":"work","type":"performance","work":{"id":"22222222-2222-2222-2222-222222222222","title":"Work","relations":[{"target-type":"artist","type":"composer","artist":{"id":"33333333-3333-3333-3333-333333333333","name":"Composer"}},{"target-type":"artist","type":"composer","artist":{"id":"33333333-3333-3333-3333-333333333333","name":"Composer"}}]}}]}`)
 rows:=dRelations(v);if len(rows)!=3{t.Fatalf("unexpected relations: %v",rows)}
 if rows[2]["role"]!="composer"{t.Fatal("missing work-level relationship")}
}
func TestDiscoveryClipsRequireOfficialChannelAndDuration(t *testing.T){
 rows:=[]discoveryEditorial{{VideoID:"abcdefghijk",ChannelID:"UCabcdefghijklmnopqrstuv",Vertical:true,Source:"https://example.org"}}
 v:=discoveryFixture(t,`{"items":[{"id":"abcdefghijk","snippet":{"channelId":"UCabcdefghijklmnopqrstuv","title":"Clip","liveBroadcastContent":"none"},"status":{"privacyStatus":"public"},"contentDetails":{"duration":"PT2M59S"}}]}`)
 if len(dClips(rows,v))!=1{t.Fatal("valid clip missing")}
 dObj(dPath(dFirst(v["items"]),"contentDetails"))["duration"]="PT3M1S"
 if len(dClips(rows,v))!=0{t.Fatal("long video accepted")}
 dObj(dPath(dFirst(v["items"]),"contentDetails"))["duration"]="PT30S"
 dObj(dPath(dFirst(v["items"]),"snippet"))["channelId"]="other"
 if len(dClips(rows,v))!=0{t.Fatal("unverified channel accepted")}
}
func TestDiscoveryEventAndChartLinks(t *testing.T){
 v:=discoveryFixture(t,`{"_embedded":{"events":[{"id":"ok","name":"Concert","url":"https://example.org/ticket","dates":{"start":{"localDate":"2027-02-01"},"status":{"code":"onsale"}}},{"id":"bad","name":"Bad","url":"javascript:alert(1)"}]}}`)
 rows:=dEvents(v);if len(rows)!=1||rows[0]["date"]!="2027-02-01"{t.Fatalf("bad event parsing: %v",rows)}
 c:=discoveryFixture(t,`{"results":{"songs":[{"data":[{"id":"one","attributes":{"name":"Song","artistName":"Artist","url":"https://music.apple.com/jp/song/one"}}]}]}}`)
 if rows:=dCharts(c);len(rows)!=1||rows[0]["rank"]!=1{t.Fatal("chart order not retained")}
}
