package org.akhq.modules;

import com.azure.data.schemaregistry.SchemaRegistryClientBuilder;
import com.azure.identity.DefaultAzureCredentialBuilder;
import com.azure.core.credential.TokenCredential;
import com.google.common.collect.ImmutableMap;
import io.confluent.kafka.schemaregistry.SchemaProvider;
import io.confluent.kafka.schemaregistry.avro.AvroSchemaProvider;
import io.confluent.kafka.schemaregistry.client.CachedSchemaRegistryClient;
import io.confluent.kafka.schemaregistry.client.SchemaRegistryClient;
import io.confluent.kafka.schemaregistry.client.rest.RestService;
import io.confluent.kafka.schemaregistry.client.security.SslFactory;
import io.confluent.kafka.schemaregistry.client.security.basicauth.BasicAuthCredentialProvider;
import io.confluent.kafka.schemaregistry.client.security.basicauth.BasicAuthCredentialProviderFactory;
import io.confluent.kafka.schemaregistry.client.security.basicauth.UserInfoCredentialProvider;
import io.confluent.kafka.schemaregistry.json.JsonSchemaProvider;
import io.confluent.kafka.schemaregistry.protobuf.ProtobufSchemaProvider;
import io.confluent.ksql.api.client.Client;
import io.confluent.ksql.api.client.ClientOptions;
import jakarta.annotation.PreDestroy;
import jakarta.inject.Inject;
import lombok.extern.slf4j.Slf4j;
import jakarta.inject.Singleton;
import org.akhq.configs.AbstractProperties;
import org.akhq.configs.Connection;
import org.akhq.configs.Default;
import org.akhq.configs.SchemaRegistryType;
import org.apache.kafka.clients.CommonClientConfigs;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.ByteArrayDeserializer;
import org.apache.kafka.common.serialization.ByteArraySerializer;
import org.codehaus.httpcache4j.uri.URIBuilder;
import org.akhq.clients.connect.KafkaConnectApiClient;

import java.time.Duration;
import java.net.URI;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

@Singleton
@Slf4j
public class KafkaModule {
    private static final String ADMIN_CLIENT_THREAD_PREFIX = "kafka-admin-client-thread";

    @Inject
    private List<Connection> connections;

    @Inject
    private List<Default> defaults;

    private static final String INVALID_CLUSTER= "Invalid cluster '";
    private static final String SCHEMA_VERSION_FETCHER = "schemaVersionFetcher";

    public List<String> getClustersList() {
        return this.connections
            .stream()
            .map(r -> r.getName().split("\\.")[0])
            .distinct()
            .collect(Collectors.toList());
    }

    public boolean clusterExists(String cluster){
        return this.getClustersList().contains(cluster);
    }

    public Connection getConnection(String cluster) throws InvalidClusterException {
        if (!this.clusterExists(cluster)) {
            throw new InvalidClusterException(INVALID_CLUSTER + cluster + "'");
        }

        return this.connections
            .stream()
            .filter(r -> r.getName().equals(cluster))
            .findFirst()
            .get();
    }

    public boolean isAzureEventHub(String clusterId) throws InvalidClusterException {
        Connection.SchemaRegistry schemaRegistry = this.getConnection(clusterId).getSchemaRegistry();
        return schemaRegistry != null && schemaRegistry.getType() == SchemaRegistryType.AZURE;
    }

    public String getAzureFullyQualifiedNamespace(String clusterId) throws InvalidClusterException {
        Connection.SchemaRegistry schemaRegistry = this.getConnection(clusterId).getSchemaRegistry();
        if (schemaRegistry == null || schemaRegistry.getUrl() == null || schemaRegistry.getUrl().isBlank()) {
            throw new IllegalArgumentException("Azure Schema Registry URL is required for cluster '" + clusterId + "'");
        }

        String configuredUrl = schemaRegistry.getUrl().trim();
        URI uri = URI.create(configuredUrl.contains("://") ? configuredUrl : "https://" + configuredUrl);
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new IllegalArgumentException("Azure Schema Registry URL does not contain a valid namespace");
        }

        return host.contains(".") ? host : host + ".servicebus.windows.net";
    }

    private Properties getDefaultsProperties(List<? extends AbstractProperties> current, String type) {
        Properties properties = new Properties();

        current
            .stream()
            .filter(r -> r.getName().equals(type))
            .forEach(r -> properties.putAll(r.getProperties()));

        return properties;
    }

    private Properties getConsumerProperties(String clusterId) throws InvalidClusterException {
        if (!this.clusterExists(clusterId)) {
            throw new InvalidClusterException(INVALID_CLUSTER + clusterId + "'");
        }

        Properties props = new Properties();
        props.putAll(this.getDefaultsProperties(this.defaults, "consumer"));
        props.putAll(this.getDefaultsProperties(this.connections, clusterId));

        if (this.isAzureEventHub(clusterId)) {
            props.putIfAbsent(CommonClientConfigs.METADATA_CLUSTER_CHECK_ENABLE_CONFIG, false);
        }

        return props;
    }

    private Properties getProducerProperties(String clusterId) throws InvalidClusterException {
        if (!this.clusterExists(clusterId)) {
            throw new InvalidClusterException(INVALID_CLUSTER + clusterId + "'");
        }

        Properties props = new Properties();
        props.putAll(this.getDefaultsProperties(this.defaults, "producer"));
        props.putAll(this.getDefaultsProperties(this.connections, clusterId));

        if (this.isAzureEventHub(clusterId)) {
            props.putIfAbsent(CommonClientConfigs.METADATA_CLUSTER_CHECK_ENABLE_CONFIG, false);
            props.putIfAbsent(CommonClientConfigs.CONNECTIONS_MAX_IDLE_MS_CONFIG, 180_000);
            props.putIfAbsent(CommonClientConfigs.METADATA_MAX_AGE_CONFIG, 180_000);
            props.putIfAbsent(ProducerConfig.REQUEST_TIMEOUT_MS_CONFIG, 60_000);
            props.putIfAbsent(ProducerConfig.MAX_REQUEST_SIZE_CONFIG, 1_000_000);
        }

        return props;
    }

    private Properties getAdminProperties(String clusterId) throws InvalidClusterException {
        if (!this.clusterExists(clusterId)) {
            throw new InvalidClusterException(INVALID_CLUSTER + clusterId + "'");
        }

        Properties props = new Properties();
        props.putAll(this.getDefaultsProperties(this.defaults, "admin"));
        props.putAll(this.getDefaultsProperties(this.connections, clusterId));

        if (this.isAzureEventHub(clusterId)) {
            props.putIfAbsent(CommonClientConfigs.METADATA_CLUSTER_CHECK_ENABLE_CONFIG, false);
        }

        return props;
    }

    private record AdminClientHolder(AdminClient client, Thread networkThread) {
        boolean isAlive() {
            return networkThread == null || networkThread.isAlive();
        }
    }

    private final Map<String, AdminClientHolder> adminClient = new ConcurrentHashMap<>();

    public AdminClient getAdminClient(String clusterId) throws InvalidClusterException {
        if (!this.clusterExists(clusterId)) {
            throw new InvalidClusterException(INVALID_CLUSTER + clusterId + "'");
        }

        return this.adminClient.compute(clusterId, (id, holder) -> {
            if (holder != null && holder.isAlive()) {
                return holder;
            }

            if (holder != null) {
                log.warn("AdminClient network thread for cluster '{}' has exited, recreating the AdminClient", id);
                closeQuietly(holder.client());
            }

            return createAdminClient(id);
        }).client();
    }

    private AdminClientHolder createAdminClient(String clusterId) {
        AdminClient client = AdminClient.create(this.getAdminProperties(clusterId));

        return new AdminClientHolder(client, findAdminClientNetworkThread(client));
    }

    /**
     * The AdminClient does not expose its network thread. Once this thread dies (fatal error, OOM...),
     * every call fails with "The AdminClient thread has exited." forever, so we keep a reference on it
     * to detect it and recreate the client.
     */
    private static Thread findAdminClientNetworkThread(AdminClient client) {
        try {
            String clientId = client.metrics()
                .keySet()
                .stream()
                .map(metricName -> metricName.tags().get("client-id"))
                .filter(Objects::nonNull)
                .findFirst()
                .orElse(null);

            if (clientId == null) {
                return null;
            }

            String threadName = ADMIN_CLIENT_THREAD_PREFIX + " | " + clientId;

            return Thread.getAllStackTraces()
                .keySet()
                .stream()
                .filter(thread -> threadName.equals(thread.getName()))
                .findFirst()
                .orElse(null);
        } catch (Exception e) {
            log.debug("Unable to find AdminClient network thread", e);
            return null;
        }
    }

    private static void closeQuietly(AdminClient client) {
        try {
            client.close(Duration.ZERO);
        } catch (Exception e) {
            log.debug("Error while closing AdminClient", e);
        }
    }

    @PreDestroy
    public void close() {
        this.adminClient.values().forEach(holder -> closeQuietly(holder.client()));
        this.adminClient.clear();
    }

    public KafkaConsumer<byte[], byte[]> getConsumer(String clusterId) throws InvalidClusterException {
        return getConsumer(clusterId, new Properties());
    }

    public KafkaConsumer<byte[], byte[]> getConsumer(String clusterId, Properties properties) throws InvalidClusterException {
        if (!this.clusterExists(clusterId)) {
            throw new InvalidClusterException(INVALID_CLUSTER + clusterId + "'");
        }

        Properties props = this.getConsumerProperties(clusterId);
        props.putAll(properties);

        if (props.containsKey(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG) &&
                props.containsKey(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG) ) {
            return new KafkaConsumer<>(props);
        } else {
            return new KafkaConsumer<>(
                    props,
                    new ByteArrayDeserializer(),
                    new ByteArrayDeserializer()
                    );
        }
    }

    private final Map<String, KafkaProducer<byte[], byte[]>> producers = new HashMap<>();

    public KafkaProducer<byte[], byte[]> getProducer(String clusterId) throws InvalidClusterException {
        if (!this.clusterExists(clusterId)) {
            throw new InvalidClusterException(INVALID_CLUSTER + clusterId + "'");
        }

        if (!this.producers.containsKey(clusterId)) {
            Properties props = this.getProducerProperties(clusterId);

            if (props.containsKey(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG) &&
                    props.containsKey(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG) ) {
                this.producers.put(clusterId, new KafkaProducer<>(props));
            } else {
                this.producers.put(clusterId, new KafkaProducer<>(
                    props,
                    new ByteArraySerializer(),
                    new ByteArraySerializer()
                ));
            }
        }

        return this.producers.get(clusterId);
    }

    public AvroSchemaProvider getAvroSchemaProvider(String clusterId) throws InvalidClusterException {
        if (!this.clusterExists(clusterId)) {
            throw new InvalidClusterException(INVALID_CLUSTER + clusterId + "'");
        }

        AvroSchemaProvider avroSchemaProvider = new AvroSchemaProvider();
        avroSchemaProvider.configure(Collections.singletonMap(
            SCHEMA_VERSION_FETCHER,
            new CachedSchemaRegistryClient(this.getRegistryRestClient(clusterId), 1000)
        ));
        return avroSchemaProvider;
    }

    public JsonSchemaProvider getJsonSchemaProvider(String clusterId) throws InvalidClusterException {
        if (!this.clusterExists(clusterId)) {
            throw new InvalidClusterException(INVALID_CLUSTER + clusterId + "'");
        }

        JsonSchemaProvider jsonSchemaProvider = new JsonSchemaProvider();
        jsonSchemaProvider.configure(Collections.singletonMap(
            SCHEMA_VERSION_FETCHER,
            new CachedSchemaRegistryClient(this.getRegistryRestClient(clusterId), 1000)
        ));

        return jsonSchemaProvider;
    }

    public ProtobufSchemaProvider getProtobufSchemaProvider(String clusterId) throws InvalidClusterException {
        if (!this.clusterExists(clusterId)) {
            throw new InvalidClusterException(INVALID_CLUSTER + clusterId + "'");
        }

        ProtobufSchemaProvider protobufSchemaProvider = new ProtobufSchemaProvider();
        protobufSchemaProvider.configure(Collections.singletonMap(
            SCHEMA_VERSION_FETCHER,
            new CachedSchemaRegistryClient(this.getRegistryRestClient(clusterId), 1000)
        ));

        return protobufSchemaProvider;
    }

    public RestService getRegistryRestClient(String clusterId) throws InvalidClusterException {
        if (!this.clusterExists(clusterId)) {
            throw new InvalidClusterException(INVALID_CLUSTER + clusterId + "'");
        }

        Connection connection = this.getConnection(clusterId);

        if (connection.getSchemaRegistry() != null) {
            RestService restService = new RestService(
                connection.getSchemaRegistry().getUrl()
            );

            if (connection.getSchemaRegistry().getProperties() != null
                && !connection.getSchemaRegistry().getProperties().isEmpty()) {

                Map<String, Object> sslConfigs =
                    connection
                        .getSchemaRegistry()
                        .getProperties()
                        .entrySet()
                        .stream()
                        .filter(e -> e.getKey().startsWith("schema.registry."))
                        .collect(Collectors.toMap(e -> e.getKey().substring("schema.registry.".length()), Map.Entry::getValue));

                SslFactory sslFactory = new SslFactory(sslConfigs);
                if (sslFactory != null && sslFactory.sslContext() != null) {
                    restService.setSslSocketFactory(sslFactory.sslContext().getSocketFactory());
                }
            }

            restService.setHttpHeaders(Collections.singletonMap("Accept", "application/json"));

            if (connection.getSchemaRegistry().getBasicAuthUsername() != null) {
                BasicAuthCredentialProvider basicAuthCredentialProvider = BasicAuthCredentialProviderFactory
                    .getBasicAuthCredentialProvider(
                        new UserInfoCredentialProvider().alias(),
                        ImmutableMap.of(
                            "schema.registry.basic.auth.user.info",
                            connection.getSchemaRegistry().getBasicAuthUsername() + ":" +
                                connection.getSchemaRegistry().getBasicAuthPassword()
                        )
                    );
                restService.setBasicAuthCredentialProvider(basicAuthCredentialProvider);
            }

            if (connection.getSchemaRegistry().getProperties() != null) {
                restService.configure(connection.getSchemaRegistry().getProperties());
            }
            return restService;
        }

        return null;
    }

    private final Map<String, SchemaRegistryClient> registryClient = new HashMap<>();


    public SchemaRegistryClient getRegistryClient(String clusterId) throws InvalidClusterException {
        if (!this.clusterExists(clusterId)) {
            throw new InvalidClusterException(INVALID_CLUSTER + clusterId + "'");
        }

        if (!this.registryClient.containsKey(clusterId)) {
            Connection connection = this.getConnection(clusterId);


            List<SchemaProvider> providers = new ArrayList<>();
            providers.add(new AvroSchemaProvider());
            providers.add(new JsonSchemaProvider());
            providers.add(new ProtobufSchemaProvider());

            SchemaRegistryClient client = new CachedSchemaRegistryClient(
                this.getRegistryRestClient(clusterId),
                1000,
                providers,
                connection.getSchemaRegistry() != null ? connection.getSchemaRegistry().getProperties() : null,
                null
            );

            this.registryClient.put(clusterId, client);
        }

        return this.registryClient.get(clusterId);
    }

    private final Map<String, Map<String, KafkaConnectApiClient>> connectRestClient = new HashMap<>();

    public Map<String, KafkaConnectApiClient> getConnectRestClient(String clusterId) throws InvalidClusterException {
        if (!this.clusterExists(clusterId)) {
            throw new InvalidClusterException(INVALID_CLUSTER + clusterId + "'");
        }

        if (!this.connectRestClient.containsKey(clusterId)) {
            Connection connection = this.getConnection(clusterId);

            if (connection.getConnect() != null && !connection.getConnect().isEmpty()) {

                Map<String, KafkaConnectApiClient> mapConnects = new HashMap<>();
                connection.getConnect().forEach(connect -> {
                    URIBuilder uri = URIBuilder.fromString(connect.getUrl().toString());

                    KafkaConnectApiClient.Builder builder = KafkaConnectApiClient
                        .builder(uri.toNormalizedURI(false).toString());

                    if (connect.getBasicAuthUsername() != null) {
                        builder.basicAuth(connect.getBasicAuthUsername(), connect.getBasicAuthPassword());
                    }

                    if (connect.getSslTrustStore() != null) {
                        builder.trustStore(connect.getSslTrustStore(), connect.getSslTrustStorePassword());
                    }

                    if (connect.getSslKeyStore() != null) {
                        builder.keyStore(connect.getSslKeyStore(), connect.getSslKeyStorePassword());
                    }

                    mapConnects.put(connect.getName(), builder.build());
                });
                this.connectRestClient.put(clusterId, mapConnects);
            }
        }

        return this.connectRestClient.get(clusterId);
    }

    private final Map<String, Map<String, Client>> ksqlDbClient = new HashMap<>();
    public Map<String, Client> getKsqlDbClient(String clusterId) throws InvalidClusterException {
        if (!this.clusterExists(clusterId)) {
            throw new InvalidClusterException(INVALID_CLUSTER + clusterId + "'");
        }

        if (!this.ksqlDbClient.containsKey(clusterId)) {
            Connection connection = this.getConnection(clusterId);

            if (connection.getKsqldb() != null && !connection.getKsqldb().isEmpty()) {
                Map<String, Client> mapKsqlDbs = new HashMap<>();
                connection.getKsqldb().forEach(ksqlDb -> {

                    URIBuilder uri = URIBuilder.fromString(ksqlDb.getUrl().toString());

                    ClientOptions options = ClientOptions.create()
                        .setHost(uri.getHost().get())
                        .setPort(uri.getPort().get())
                        .setUseTls(ksqlDb.isUseTls())
                        .setUseAlpn(ksqlDb.isUseAlpn())
                        .setVerifyHost(ksqlDb.isVerifyHost());
                    if (ksqlDb.getBasicAuthUsername() != null && ksqlDb.getBasicAuthPassword() != null) {
                        options.setBasicAuthCredentials(ksqlDb.getBasicAuthUsername(), ksqlDb.getBasicAuthPassword());
                    }
                    Client client = Client.create(options);

                    mapKsqlDbs.put(ksqlDb.getName(), client);
                });
                this.ksqlDbClient.put(clusterId, mapKsqlDbs);
            }
        }

        return this.ksqlDbClient.get(clusterId);
    }

    private final Map<String, com.azure.data.schemaregistry.SchemaRegistryClient> azureSchemaRegistryClient = new HashMap<>();
    private final Map<String, TokenCredential> azureSchemaRegistryCredentials = new HashMap<>();

    public TokenCredential getAzureSchemaRegistryCredential(String clusterId) throws InvalidClusterException {
        if (!this.clusterExists(clusterId)) {
            throw new InvalidClusterException(INVALID_CLUSTER + clusterId + "'");
        }
        return this.azureSchemaRegistryCredentials.computeIfAbsent(
            clusterId,
            ignored -> new DefaultAzureCredentialBuilder().build()
        );
    }

    public com.azure.data.schemaregistry.SchemaRegistryClient getAzureSchemaRegistryClient(String clusterId) throws InvalidClusterException {
        if (!this.clusterExists(clusterId)) {
            throw new InvalidClusterException(INVALID_CLUSTER + clusterId + "'");
        }
        if(!this.azureSchemaRegistryClient.containsKey(clusterId)){
            // Create Schema Registry client
            com.azure.data.schemaregistry.SchemaRegistryClient client = new  SchemaRegistryClientBuilder()
                .fullyQualifiedNamespace(getAzureFullyQualifiedNamespace(clusterId))
                .credential(getAzureSchemaRegistryCredential(clusterId))
                .buildClient();
            azureSchemaRegistryClient.put(clusterId, client);
        }
        return azureSchemaRegistryClient.get(clusterId);
    }

    public String getAzureGroupeName (String clusterId) throws InvalidClusterException {
        if (!this.clusterExists(clusterId)) {
            throw new InvalidClusterException(INVALID_CLUSTER + clusterId + "'");
        }
        Connection connection = this.getConnection(clusterId);
        Connection.SchemaRegistry schemaRegistry = connection.getSchemaRegistry();
        Map<String, String> properties = schemaRegistry.getProperties();
        return properties.get("schema.group");
    }
}
