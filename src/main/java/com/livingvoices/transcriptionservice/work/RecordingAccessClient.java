package com.livingvoices.transcriptionservice.work;

import java.net.http.HttpClient;
import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;

@Service
public class RecordingAccessClient {

    private final RestClient client;

    public RecordingAccessClient(
            @Value("${RECORDING_SERVICE_URL:http://localhost:9001}")
            String baseUrl) {

        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(1))
                .build();

        var factory =
                new JdkClientHttpRequestFactory(httpClient);

        factory.setReadTimeout(Duration.ofSeconds(2));

        this.client = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(factory)
                .build();
    }

    public boolean canAccess(Long recordingId, Jwt jwt) {

        try {
            var response = client.get()
                    .uri("/recordings/{id}", recordingId)
                    .headers(headers ->
                            headers.setBearerAuth(jwt.getTokenValue()))
                    .retrieve()
                    .toBodilessEntity();

            return response.getStatusCode().value() == 200;

        } catch (RestClientResponseException ex) {

            int status = ex.getStatusCode().value();

            if (status == 401 || status == 403 || status == 404) {
                return false;
            }

            throw unavailable();

        } catch (RestClientException ex) {
            throw unavailable();
        }
    }

    private ResponseStatusException unavailable() {
        return new ResponseStatusException(
                HttpStatus.SERVICE_UNAVAILABLE,
                "Recording access could not be verified");
    }
}
