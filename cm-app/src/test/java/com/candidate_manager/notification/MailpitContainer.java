package com.candidate_manager.notification;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.web.client.RestClient;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;

import java.util.ArrayList;
import java.util.List;

public class MailpitContainer extends GenericContainer<MailpitContainer> {

    private static final int SMTP_PORT = 1025;
    private static final int HTTP_PORT = 8025;

    public MailpitContainer() {
        super(DockerImageName.parse("axllent/mailpit:v1.21"));
        withExposedPorts(SMTP_PORT, HTTP_PORT);
        waitingFor(Wait.forHttp("/api/v1/messages").forPort(HTTP_PORT));
    }

    public int smtpPort() {
        return getMappedPort(SMTP_PORT);
    }

    public List<ReceivedMail> mailsTo(String address) {
        JsonNode messages = client().get().uri("/api/v1/messages?limit=1000").retrieve().body(JsonNode.class);
        List<ReceivedMail> received = new ArrayList<>();
        for (JsonNode message : messages.path("messages")) {
            boolean addressed = false;
            for (JsonNode recipient : message.path("To")) {
                addressed |= address.equalsIgnoreCase(recipient.path("Address").asText());
            }
            if (addressed) {
                JsonNode full = client().get().uri("/api/v1/message/{id}", message.path("ID").asText()).retrieve().body(JsonNode.class);
                received.add(new ReceivedMail(full.path("Subject").asText(), full.path("Text").asText(), full.path("HTML").asText(),
                        full.path("From").path("Address").asText()));
            }
        }
        return received;
    }

    private RestClient client() {
        return RestClient.builder().baseUrl("http://%s:%d".formatted(getHost(), getMappedPort(HTTP_PORT))).build();
    }

    public record ReceivedMail(String subject, String text, String html, String from) {
    }
}
