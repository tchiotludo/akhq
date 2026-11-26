package org.akhq.modules.schemaregistry;

import com.azure.core.credential.AccessToken;
import com.azure.core.credential.TokenCredential;
import com.azure.core.credential.TokenRequestContext;
import com.azure.core.exception.ResourceNotFoundException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import org.akhq.modules.KafkaModule;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Singleton
public class AzureSchemaRegistryRestClient {
    private static final String API_VERSION = "2023-07-01";
    private static final String EVENT_HUBS_SCOPE = "https://eventhubs.azure.net/.default";

    private final KafkaModule kafkaModule;
    private final HttpClient httpClient = HttpClient.newHttpClient();
    private final ObjectMapper objectMapper = new ObjectMapper();

    public record SchemaVersion(String id, int version, String definition, String contentType) {
        public boolean isAvro() {
            return contentType != null && contentType.toLowerCase(Locale.ROOT).contains("serialization=avro");
        }
    }

    @Inject
    public AzureSchemaRegistryRestClient(KafkaModule kafkaModule) {
        this.kafkaModule = kafkaModule;
    }

    public List<String> listSchemas(String clusterId, String groupName) throws IOException {
        String url = buildBaseUrl(clusterId) + "/$schemagroups/" + pathSegment(groupName) + "/schemas?api-version=" + API_VERSION;
        List<String> schemas = new ArrayList<>();
        Set<String> visitedUrls = new HashSet<>();

        while (url != null) {
            if (!visitedUrls.add(url)) {
                break;
            }
            JsonNode response = getJson(clusterId, url);
            JsonNode values = response.path("Value");
            if (values.isArray()) {
                values.forEach(value -> schemas.add(value.asText()));
            }
            url = nextLink(response, clusterId, url);
        }

        return schemas;
    }

    public List<Integer> listSchemaVersions(String clusterId, String groupName, String schemaName) throws IOException {
        String url = buildBaseUrl(clusterId)
            + "/$schemagroups/"
            + pathSegment(groupName)
            + "/schemas/"
            + pathSegment(schemaName)
            + "/versions?api-version="
            + API_VERSION;
        List<Integer> versions = new ArrayList<>();
        Set<String> visitedUrls = new HashSet<>();

        while (url != null) {
            if (!visitedUrls.add(url)) {
                break;
            }
            JsonNode response = getJson(clusterId, url);
            JsonNode values = response.path("Value");
            if (values.isArray()) {
                values.forEach(value -> versions.add(value.asInt()));
            }
            url = nextLink(response, clusterId, url);
        }

        return versions.stream().distinct().sorted().toList();
    }

    public SchemaVersion getSchemaVersion(String clusterId, String groupName, String schemaName, int version) throws IOException {
        String url = buildBaseUrl(clusterId)
            + "/$schemagroups/"
            + pathSegment(groupName)
            + "/schemas/"
            + pathSegment(schemaName)
            + "/versions/"
            + version
            + "?api-version="
            + API_VERSION;

        HttpResponse<String> response = send(clusterId, url, "GET");
        String schemaId = response.headers().firstValue("Schema-Id")
            .orElseThrow(() -> new IOException("Azure Schema Registry response has no Schema-Id header"));
        int schemaVersion = response.headers().firstValue("Schema-Version")
            .map(Integer::parseInt)
            .orElse(version);
        String contentType = response.headers().firstValue("Content-Type").orElse("");
        return new SchemaVersion(schemaId, schemaVersion, response.body(), contentType);
    }

    public void deleteSchema(String clusterId, String groupName, String schemaName) throws IOException {
        String url = buildBaseUrl(clusterId)
            + "/$schemagroups/"
            + pathSegment(groupName)
            + "/schemas/"
            + pathSegment(schemaName)
            + "?api-version="
            + API_VERSION;
        send(clusterId, url, "DELETE");
    }

    public void deleteSchemaVersion(String clusterId, String groupName, String schemaName, int version) throws IOException {
        String url = buildBaseUrl(clusterId)
            + "/$schemagroups/"
            + pathSegment(groupName)
            + "/schemas/"
            + pathSegment(schemaName)
            + "/versions/"
            + version
            + "?api-version="
            + API_VERSION;
        send(clusterId, url, "DELETE");
    }

    private JsonNode getJson(String clusterId, String url) throws IOException {
        return objectMapper.readTree(send(clusterId, url, "GET").body());
    }

    private HttpResponse<String> send(String clusterId, String url, String method) throws IOException {
        TokenCredential credential = kafkaModule.getAzureSchemaRegistryCredential(clusterId);
        AccessToken accessToken = credential
            .getToken(new TokenRequestContext().addScopes(EVENT_HUBS_SCOPE))
            .block();
        if (accessToken == null) {
            throw new IOException("Azure Schema Registry authentication did not return an access token");
        }

        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
            .header("Accept", "application/json")
            .header("Content-Type", "application/json")
            .header("Authorization", "Bearer " + accessToken.getToken())
            .method(method, HttpRequest.BodyPublishers.noBody())
            .build();

        try {
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 404) {
                throw new ResourceNotFoundException(response.body(), null);
            }
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new IOException("Azure Schema Registry REST request failed with HTTP "
                    + response.statusCode() + ": " + response.body());
            }
            return response;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while calling Azure Schema Registry REST API", exception);
        }
    }

    private String nextLink(JsonNode response, String clusterId, String currentUrl) {
        String nextLink = response.path("NextLink").asText(null);
        if (nextLink == null || nextLink.isBlank()) {
            return null;
        }
        String resolvedUrl;
        if (nextLink.startsWith("http://") || nextLink.startsWith("https://")) {
            resolvedUrl = nextLink;
        } else {
            resolvedUrl = buildBaseUrl(clusterId) + (nextLink.startsWith("/") ? nextLink : "/" + nextLink);
        }
        return paginationOffset(currentUrl) == paginationOffset(resolvedUrl) ? null : resolvedUrl;
    }

    private static int paginationOffset(String url) {
        String query = URI.create(url).getRawQuery();
        if (query == null) {
            return 0;
        }
        for (String parameter : query.split("&")) {
            String[] parts = parameter.split("=", 2);
            if (parts.length == 2 && "$skip".equalsIgnoreCase(URLDecoder.decode(parts[0], StandardCharsets.UTF_8))) {
                return Integer.parseInt(URLDecoder.decode(parts[1], StandardCharsets.UTF_8));
            }
        }
        return 0;
    }

    private String buildBaseUrl(String clusterId) {
        String namespace = kafkaModule.getConnection(clusterId).getSchemaRegistry().getUrl();
        String fullyQualifiedNamespace = namespace.contains(".")
            ? namespace
            : namespace + ".servicebus.windows.net";
        return "https://" + fullyQualifiedNamespace;
    }

    private static String pathSegment(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }
}