package com.linguamate.email;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.*;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;

interface Delivery {
    void deliver(String recipient,String subject,String text);

    class Failed extends RuntimeException {
        Failed() { super("Mail delivery failed"); }
    }
}

record LocalDelivery(Path dir) implements Delivery {
    public void deliver(String recipient,String subject,String text) {
        try {
            Files.createDirectories(dir);
            var path=dir.resolve(UUID.randomUUID()+".txt");
            Files.writeString(path,"To: "+recipient+"\nSubject: "+subject+"\n"+text,StandardOpenOption.CREATE_NEW);
        } catch (IOException ex) { throw new Failed(); }
    }
}

final class ResendDelivery implements Delivery {
    private final URI endpoint;
    private final String key, from;
    private final ObjectMapper json;
    private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();

    ResendDelivery(URI endpoint,String key,String from,ObjectMapper json) {
        this.endpoint=endpoint;
        this.key=key;
        this.from=from;
        this.json=json;
    }

    public void deliver(String recipient,String subject,String text) {
        try {
            var body=json.writeValueAsBytes(Map.of("from",from,"to",List.of(recipient),"subject",subject,"text",text));
            var request=HttpRequest.newBuilder(endpoint).timeout(Duration.ofSeconds(8))
                .header("Content-Type","application/json").header("Authorization","Bearer "+key)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body)).build();
            int code=http.send(request,HttpResponse.BodyHandlers.discarding()).statusCode();
            if (code<200 || code>=300) throw new Failed();
        } catch (IOException e) { throw new Failed(); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new Failed(); }
    }
}
