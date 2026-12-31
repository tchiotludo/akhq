package org.akhq.modules;

import com.azure.core.credential.TokenCredential;
import com.azure.core.management.AzureEnvironment;
import com.azure.core.management.profile.AzureProfile;
import com.azure.resourcemanager.eventhubs.EventHubsManager;
import com.azure.resourcemanager.eventhubs.models.EventHubNamespace;
import com.azure.resourcemanager.resources.ResourceManager;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import org.akhq.configs.Connection;
import org.akhq.models.Config;

import java.io.IOException;
import java.net.URI;
import java.util.List;

@Singleton
public class AzureEventHubManagementClient {
    private static final long MILLIS_PER_DAY = 86_400_000L;

    private final KafkaModule kafkaModule;

    @Inject
    public AzureEventHubManagementClient(KafkaModule kafkaModule) {
        this.kafkaModule = kafkaModule;
    }

    public void createEventHub(String clusterId, String eventHubName, int partitionCount, List<Config> configs) throws IOException {
        Connection.SchemaRegistry schemaRegistry = kafkaModule.getConnection(clusterId).getSchemaRegistry();
        String namespace = namespace(schemaRegistry.getUrl());

        if (partitionCount < 1) {
            throw new IllegalArgumentException("Azure Event Hub partition count must be greater than zero");
        }

        TokenCredential credential = kafkaModule.getAzureSchemaRegistryCredential(clusterId);
        try {
            EventHubNamespace eventHubNamespace = findNamespace(credential, namespace);
            EventHubsManager eventHubsManager = EventHubsManager.authenticate(
                credential,
                new AzureProfile(null, eventHubNamespace.manager().subscriptionId(), AzureEnvironment.AZURE)
            );
            eventHubsManager
                .eventHubs()
                .define(eventHubName)
                .withExistingNamespace(eventHubNamespace.resourceGroupName(), eventHubNamespace.name())
                .withPartitionCount(partitionCount)
                .withRetentionPeriodInDays(retentionInDays(configs))
                .create();
        } catch (RuntimeException exception) {
            throw new IOException("Azure Event Hub creation failed: " + exception.getMessage(), exception);
        }
    }

    private EventHubNamespace findNamespace(TokenCredential credential, String namespace) throws IOException {
        ResourceManager.Authenticated resourceManager = ResourceManager.authenticate(
            credential,
            new AzureProfile(null, null, AzureEnvironment.AZURE)
        );

        for (var subscription : resourceManager.subscriptions().list()) {
            String subscriptionId = subscription.subscriptionId();
            EventHubsManager eventHubsManager = EventHubsManager.authenticate(
                credential,
                new AzureProfile(null, subscriptionId, AzureEnvironment.AZURE)
            );
            for (EventHubNamespace candidate : eventHubsManager.namespaces().list()) {
                if (namespace.equalsIgnoreCase(candidate.name())) {
                    return candidate;
                }
            }
        }

        throw new IOException("Azure Event Hubs namespace '" + namespace
            + "' was not found in the subscriptions visible to DefaultAzureCredential");
    }

    private static int retentionInDays(List<Config> configs) {
        long retentionMillis = MILLIS_PER_DAY;
        for (Config config : configs) {
            if ("retention.ms".equals(config.getName())) {
                try {
                    retentionMillis = Long.parseLong(config.getValue());
                } catch (NumberFormatException exception) {
                    throw new IllegalArgumentException("Azure retention.ms must be a valid number", exception);
                }
            }
        }
        return Math.toIntExact(Math.max(1L, (retentionMillis + MILLIS_PER_DAY - 1) / MILLIS_PER_DAY));
    }

    private static String namespace(String url) {
        String value = url == null ? "" : url.trim();
        if (value.contains("://")) {
            value = URI.create(value).getHost();
        }
        int separator = value.indexOf('.');
        return separator > 0 ? value.substring(0, separator) : value;
    }
}