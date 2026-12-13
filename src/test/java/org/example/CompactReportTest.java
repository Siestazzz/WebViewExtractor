package org.example;
import com.google.gson.*;
import java.nio.file.*;
public class CompactReportTest {
    public static void main(String[] args)throws Exception{
        JsonObject full=JsonParser.parseString("""
        {"status":"partial","activities":[{"activity":"test.Host","facts":[
          {"kind":"bridge","webview":{"id":"a","type":"test.View"},"implementation":"test.Bridge","members":[{"signature":"Ltest/Bridge;->go()V"}]},
          {"kind":"bridge","webview":{"id":"a","type":"test.View"},"implementation":"test.Bridge","members":[{"signature":"Ltest/Bridge;->go()V"}]},
          {"kind":"bridge","webview":{"id":"b","type":"test.View"},"implementation":"test.Other","members":[]},
          {"kind":"callback","webview":{"id":"a","type":"test.View"},"members":[{"signature":"Ltest/Client;->onPageFinished()V"}]},
          {"kind":"setting","webview":{"id":"a","type":"test.View"},"api":"Ltest/Settings;->setJavaScriptEnabled(Z)V","arguments":[{}, {"kind":"literal","literal":"1"}]},
          {"kind":"setting","webview":{"id":"a","type":"test.View"},"api":"Ltest/Settings;->setPair(ILjava/lang/String;)V","arguments":[{}, {"kind":"union","args":[{"literal":"1"},{"literal":"2"}]}, {"kind":"unknown"}]}
        ]}]}
        """).getAsJsonObject();
        JsonObject compact=CompactReport.project(full),counts=compact.getAsJsonObject("counts");
        if(counts.get("webviews").getAsInt()!=1||counts.get("bridges").getAsInt()!=2||counts.get("settings").getAsInt()!=2||counts.get("callbacks").getAsInt()!=1)throw new AssertionError(compact);
        JsonObject view=compact.getAsJsonArray("activities").get(0).getAsJsonObject().getAsJsonArray("webviews").get(0).getAsJsonObject();
        if(view.get("merged_count").getAsInt()!=2 || !view.get("bridges").equals(JsonParser.parseString("""
            ["Ltest/Bridge;","Ltest/Other;"]
            """)))throw new AssertionError(view);
        var settings=view.getAsJsonArray("settings");
        if(!settings.get(0).getAsString().endsWith(" = [true]") ||
           !settings.get(1).getAsString().endsWith(" = [{\"alternatives\":[\"1\",\"2\"]},null]"))throw new AssertionError(settings);
        Path dir=Files.createTempDirectory("compact-report-test");
        long priorNanos=Main.reportWriteNanos,priorFiles=Main.reportWrites,started=System.nanoTime();
        Main.write(dir.resolve("capabilities.json"),full);
        long wallNanos=System.nanoTime()-started,reportedNanos=Main.reportWriteNanos-priorNanos;
        if(reportedNanos<=0||reportedNanos>wallNanos)throw new AssertionError("Report time double counts nested exports");
        if(Main.reportWrites-priorFiles!=3)throw new AssertionError("Report file count differs");
        if(!JsonParser.parseString(Files.readString(dir.resolve("capabilities.compact.json"))).equals(compact))throw new AssertionError("projection differs");
        String formatted=Files.readString(dir.resolve("capabilities.compact.json"));
        if(formatted.indexOf("\"methods\"")<formatted.indexOf("\"activities\"") ||
           !compact.get("methods").equals(JsonParser.parseString("""
              {"Ltest/Bridge;":["go()V"],"Ltest/Other;":[]}
              """)))throw new AssertionError(formatted);
        if(!compact.get("callback_methods").equals(JsonParser.parseString("""
            {"unknown":[["Ltest/Client;->onPageFinished()V"]]}
            """)))throw new AssertionError("Missing implementation should retain member owner");
        checkVariants();
        JsonObject countOnly=CompactReport.countsOnly(compact);
        if(!countOnly.get("counts").equals(compact.get("counts"))||countOnly.has("methods")||countOnly.has("callback_methods")||countOnly.toString().contains("->"))throw new AssertionError("counts-only leaks methods or changes totals");
        if(!JsonParser.parseString(Files.readString(dir.resolve("capabilities.counts.json"))).equals(countOnly))throw new AssertionError("counts projection differs");
        if(!Files.readString(dir.resolve("capabilities.counts.json")).contains("\n  "))throw new AssertionError("counts not formatted");
        JsonArray shuffled=JsonParser.parseString("""
          [{"signature":"Z","counts":{"bridges":1,"callbacks":2,"settings":9}},
           {"signature":"B","counts":{"bridges":2,"callbacks":0,"settings":0}},
           {"signature":"Y","counts":{"bridges":1,"callbacks":3,"settings":0}},
           {"signature":"A","counts":{"bridges":1,"callbacks":2,"settings":9}},
           {"signature":"X","counts":{"bridges":1,"callbacks":2,"settings":10}}]
          """).getAsJsonArray();
        JsonArray ranked=CompactReport.sorted(shuffled);
        String names="";for(JsonElement row:ranked)names+=row.getAsJsonObject().get("signature").getAsString();
        if(!names.equals("BYXAZ"))throw new AssertionError("priority order: "+names);
        JsonObject hostCopy=full.getAsJsonArray("activities").get(0).getAsJsonObject().deepCopy();
        hostCopy.addProperty("activity","test.Higher");hostCopy.getAsJsonArray("facts").add(hostCopy.getAsJsonArray("facts").get(2).deepCopy());
        JsonObject extra=hostCopy.getAsJsonArray("facts").get(6).getAsJsonObject();extra.addProperty("implementation","test.Extra");
        full.getAsJsonArray("activities").add(hostCopy);
        extra.add("members",JsonParser.parseString("""
            [{"signature":"Ltest/Bridge;->go(I)V"}]
            """));
        JsonObject combined=CompactReport.project(full);
        if(combined.getAsJsonObject("methods").getAsJsonArray("Ltest/Bridge;").size()!=2)
            throw new AssertionError("Global overloads lost");
        JsonArray sortedHosts=combined.getAsJsonArray("activities");
        if(sortedHosts.get(1).getAsJsonObject().getAsJsonObject("counts").get("bridges").getAsInt()!=2)
            throw new AssertionError("Global union leaked into host totals");
        if(!sortedHosts.get(0).getAsJsonObject().get("signature").getAsString().equals("Ltest/Higher;"))throw new AssertionError("host sort");
        JsonArray sortedViews=sortedHosts.get(1).getAsJsonObject().getAsJsonArray("webviews");
        if(sortedViews.get(0).getAsJsonObject().getAsJsonObject("counts").get("callbacks").getAsInt()!=1)throw new AssertionError("view sort");
        if(CompactReport.project(new JsonObject()).getAsJsonArray("activities").size()!=0)throw new AssertionError();
        System.out.println("CompactReportTest PASS: receiver isolation, deduplication, settings parameters, union, unknown, fallback, counts, atomic export.");
    }
    static void checkVariants(){
        JsonObject result=CompactReport.project(JsonParser.parseString("""
          {"activities":[
           {"activity":"a.A","facts":[
            {"kind":"callback","implementation":"a.Sub","webview":{"type":"a.View","id":"1"},"members":[{"signature":"La/Base;->f()V"}]},
            {"kind":"callback","implementation":"a.Sub","webview":{"type":"a.View","id":"2"},"members":[{"signature":"La/Base;->f()V"}]},
            {"kind":"callback","implementation":"a.Other","webview":{"type":"a.View","id":"2"},"members":[]}]},
           {"activity":"a.B","facts":[
            {"kind":"callback","implementation":"a.Sub","webview":{"type":"a.View","id":"3"},"members":[{"signature":"La/Sub;->g()V"}]},
            {"kind":"callback","implementation":"a.Other","webview":{"type":"a.View","id":"3"},"members":[{"signature":"La/Base;->g()V"}]}]}
          ]}
          """).getAsJsonObject());
        if(!result.get("callback_methods").equals(JsonParser.parseString("""
            {"La/Sub;":[["La/Base;->f()V"],["La/Sub;->g()V"]],"La/Other;":[[],["La/Base;->g()V"]]}
            """)))throw new AssertionError(result);
        for(int i=0;i<2;i++){
            var view=result.getAsJsonArray("activities").get(i).getAsJsonObject().getAsJsonArray("webviews").get(0).getAsJsonObject();
            if(view.getAsJsonObject("counts").get("callbacks").getAsInt()!=2)throw new AssertionError(view);
            for(String key:java.util.List.of("La/Sub;","La/Other;"))
                if(!view.getAsJsonObject("callbacks").get(key).toString().equals("["+i+"]"))throw new AssertionError(view);
        }
    }
}
