package com.linguamate.email;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.system.*;
import java.net.*;
import java.nio.file.*;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;

@ExtendWith(OutputCaptureExtension.class)
class MailTest {
    @Test void local(@TempDir Path dir, CapturedOutput output) throws Exception {
        var mail=new AccountMail("local","http://localhost:5173",dir.toString(),"","",new ObjectMapper());
        assertTrue(mail.verificationNotice(true).contains("未发送到真实邮箱"));
        mail.send("test@example.org","token-marker",false);
        try(var files=Files.list(dir)){
            assertTrue(Files.readString(files.findFirst().orElseThrow()).contains("/verify-email#token=token-marker"));
        }
        assertFalse(output.getAll().contains("token-marker"));
    }

    @Test void retryAfterProviderError(CapturedOutput output) throws Exception {
        var stub=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        var calls=new AtomicInteger();
        stub.createContext("/emails",e->{
            String body=new String(e.getRequestBody().readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);
            int status=body.contains("token-marker") && body.contains("<p>test</p>") && "Bearer demo".equals(e.getRequestHeaders().getFirst("Authorization"))
                ? (calls.incrementAndGet()==1?503:200) : 400;
            e.sendResponseHeaders(status,0);
            e.getResponseBody().write("{\"id\":\"demo-id\"}".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            e.close();
        });
        stub.start();
        try {
            var delivery=new ResendDelivery(URI.create("http://127.0.0.1:"+stub.getAddress().getPort()+"/emails"),
                "demo","test@example.org",new ObjectMapper());
            assertThrows(Delivery.Failed.class,()->delivery.deliver("a@example.org","Verify","token-marker","<p>test</p>"));
            delivery.deliver("a@example.org","Verify","token-marker","<p>test</p>");
            assertEquals(2,calls.get());
            assertFalse(output.getAll().contains("token-marker"));
        } finally {stub.stop(0);}
    }

    @Test void devAndProdModes() {
        var json=new ObjectMapper();
        assertTrue(new AccountMail("auto","http://127.0.0.1:5179",".","","",json).local());
        assertFalse(new AccountMail("auto","http://127.0.0.1:5179",".","demo","",json).local());
        assertThrows(IllegalArgumentException.class,()->new AccountMail("auto","http://example.org",".","demo","",json));
        assertThrows(IllegalArgumentException.class,()->new AccountMail("resend","http://localhost:5179",".","demo","a@example.org",json));
    }
}
