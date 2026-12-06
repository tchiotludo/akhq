package org.akhq.repositories;

import com.google.common.collect.ImmutableMap;
import com.google.common.collect.Iterables;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import io.confluent.kafka.schemaregistry.client.rest.exceptions.RestClientException;
import io.micronaut.context.ApplicationContext;
import io.micronaut.retry.annotation.Retryable;
import org.akhq.models.ConnectDefinition;
import org.akhq.models.ConnectPlugin;
import org.akhq.models.audit.ConnectAuditEvent;
import org.akhq.modules.AuditModule;
import org.akhq.modules.KafkaModule;
import org.akhq.utils.PagedList;
import org.akhq.utils.Pagination;
import org.akhq.clients.connect.KafkaConnectApiClient;
import org.akhq.clients.connect.dto.ConnectorExpanded;
import org.akhq.clients.connect.dto.ConnectorStatus;
import org.akhq.clients.connect.dto.ConnectorPluginInfo;
import org.akhq.clients.connect.dto.ConnectorPluginValidation;
import org.akhq.clients.connect.error.ConnectBadRequestException;
import org.akhq.clients.connect.error.ConnectConflictException;
import org.akhq.clients.connect.error.ConnectNotFoundException;
import org.akhq.clients.connect.error.ConnectRebalanceException;

import io.micronaut.scheduling.TaskExecutors;
import jakarta.inject.Inject;
import jakarta.inject.Named;
import jakarta.inject.Singleton;

import java.io.IOException;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.stream.Collectors;

@Singleton
public class ConnectRepository extends AbstractRepository {
    @Inject
    private KafkaModule kafkaModule;

    @Inject
    private AuditModule auditModule;

    @Inject
    private ApplicationContext applicationContext;

    @Inject
    @Named(TaskExecutors.BLOCKING)
    private ExecutorService executorService;

    private static final Gson gson = new GsonBuilder().setPrettyPrinting().create();

    @Retryable(includes = {
        ConnectConflictException.class,
        ConnectNotFoundException.class,
        ConnectBadRequestException.class,
        ConnectRebalanceException.class
    }, delay = "3s", attempts = "5")
    public ConnectDefinition getDefinition(String clusterId, String connectId, String name) {
        var client = this.kafkaModule.getConnectRestClient(clusterId).get(connectId);
        return new ConnectDefinition(
            client.getConnector(name),
            client.getConnectorStatus(name)
        );
    }

    @Retryable(includes = {
        ConnectConflictException.class,
        ConnectNotFoundException.class,
        ConnectBadRequestException.class,
        ConnectRebalanceException.class
    }, delay = "3s", attempts = "5")
    public PagedList<ConnectDefinition> getPaginatedDefinitions (String clusterId, String connectId, Pagination pagination, Optional<String> search, Optional<String> status, List<String> filters)
            throws IOException, RestClientException, ExecutionException, InterruptedException{
        KafkaConnectApiClient client = this.kafkaModule.getConnectRestClient(clusterId).get(connectId);
        List<String> names = getFilteredConnectorNames(client, search, status, filters);

        // Only fetch the full definitions (info + status) of the connectors of the requested page:
        // the expanded listing of every connector can be too large on big Connect clusters
        return PagedList.of(names, pagination, page -> fetchDefinitions(client, page));
    }

    public ConnectorStatus getStatus(String clusterId, String connectId, String name) {
        return this.kafkaModule.getConnectRestClient(clusterId).get(connectId).getConnectorStatus(name);
    }

    public List<ConnectDefinition> getDefinitions(String clusterId, String connectId, Optional<String> search, Optional<String> status, List<String> filters) {
        KafkaConnectApiClient client = this.kafkaModule.getConnectRestClient(clusterId).get(connectId);

        return fetchDefinitions(client, getFilteredConnectorNames(client, search, status, filters));
    }

    private List<String> getFilteredConnectorNames(KafkaConnectApiClient client, Optional<String> search, Optional<String> status, List<String> filters) {
        List<String> names = client.getConnectorNames()
            .stream()
            .filter(name -> isSearchMatch(search, name) && isMatchRegex(filters, name))
            .sorted()
            .collect(Collectors.toList());

        if (status.isPresent() && !status.get().isEmpty() && !names.isEmpty()) {
            Map<String, ConnectorExpanded> statuses = client.getConnectorsStatus();

            names.removeIf(name -> {
                ConnectorExpanded expanded = statuses.get(name);
                if (expanded == null || expanded.getStatus() == null || expanded.getStatus().getTasks() == null) {
                    return true;
                }

                return expanded.getStatus().getTasks().stream().noneMatch(
                    task -> status.get().equalsIgnoreCase(task.getState())
                );
            });
        }

        return names;
    }

    private List<ConnectDefinition> fetchDefinitions(KafkaConnectApiClient client, List<String> names) {
        List<CompletableFuture<Optional<ConnectDefinition>>> futures = names
            .stream()
            .map(name -> CompletableFuture.supplyAsync(() -> fetchDefinition(client, name), executorService))
            .toList();

        try {
            return futures
                .stream()
                .map(CompletableFuture::join)
                .flatMap(Optional::stream)
                .collect(Collectors.toList());
        } catch (CompletionException e) {
            if (e.getCause() instanceof RuntimeException cause) {
                throw cause;
            }
            throw e;
        }
    }

    private Optional<ConnectDefinition> fetchDefinition(KafkaConnectApiClient client, String name) {
        try {
            return Optional.of(new ConnectDefinition(client.getConnector(name), client.getConnectorStatus(name)));
        } catch (ConnectNotFoundException e) {
            // connector deleted between the listing and the fetch
            return Optional.empty();
        }
    }

    public Optional<ConnectPlugin> validatePlugin(String clusterId, String connectId, String className,
                                                  Map<String, String> configs) {
        return this.kafkaModule
            .getConnectRestClient(clusterId)
            .get(connectId)
            .getConnectorPlugins()
            .stream()
            .filter(p -> p.getClassName().equals(className))
            .map(p -> mapToConnectPlugin(p, clusterId, connectId, configs))
            .findFirst();
    }

    public List<ConnectPlugin> getPlugins(String clusterId, String connectId) {
        return this.kafkaModule
            .getConnectRestClient(clusterId)
            .get(connectId)
            .getConnectorPlugins()
            .stream()
            .map(p -> mapToConnectPlugin(p, clusterId, connectId))
            .collect(Collectors.toList());
    }

    public ConnectDefinition create(String clusterId, String connectId, String name, Map<String, String> configs) {
        try {
            this.kafkaModule
                .getConnectRestClient(clusterId)
                .get(connectId)
                .createConnector(name, configs);
        } catch (ConnectBadRequestException e) {
            throw new IllegalArgumentException(e);
        }

        auditModule.save(ConnectAuditEvent.newConnector(clusterId, connectId, name));
        return getDefinition(clusterId, connectId, name);
    }

    @Retryable(includes = {
        ConnectConflictException.class,
        ConnectNotFoundException.class,
        ConnectBadRequestException.class
    }, delay = "3s", attempts = "5")
    public ConnectDefinition update(String clusterId, String connectId, String name, Map<String, String> configs) {
        try {
            this.kafkaModule
                .getConnectRestClient(clusterId)
                .get(connectId)
                .updateConnectorConfig(name, configs);
        } catch (ConnectBadRequestException e) {
            throw new IllegalArgumentException(e);
        }

        auditModule.save(ConnectAuditEvent.updateConnector(clusterId, connectId, name));
        return getDefinition(clusterId, connectId, name);
    }

    public void delete(String clusterId, String connectId, String name) {
        try {
            this.kafkaModule
                .getConnectRestClient(clusterId)
                .get(connectId)
                .deleteConnector(name);
            auditModule.save(ConnectAuditEvent.deleteConnector(clusterId, connectId, name));
        } catch (ConnectBadRequestException e) {
            throw new IllegalArgumentException(e);
        }
    }

    public void pause(String clusterId, String connectId, String name) {
        try {
            this.kafkaModule
                .getConnectRestClient(clusterId)
                .get(connectId)
                .pauseConnector(name);
            auditModule.save(ConnectAuditEvent.pauseConnector(clusterId, connectId, name));
        } catch (ConnectBadRequestException e) {
            throw new IllegalArgumentException(e);
        }
    }

    public void resume(String clusterId, String connectId, String name) {
        try {
            this.kafkaModule
                .getConnectRestClient(clusterId)
                .get(connectId)
                .resumeConnector(name);
            auditModule.save(ConnectAuditEvent.resumeConnector(clusterId, connectId, name));
        } catch (ConnectBadRequestException e) {
            throw new IllegalArgumentException(e);
        }
    }

    public boolean restart(String clusterId, String connectId, String name) {
        try {
            this.kafkaModule
                .getConnectRestClient(clusterId)
                .get(connectId)
                .restartConnector(name);
            auditModule.save(ConnectAuditEvent.restartConnector(clusterId, connectId, name));
            return true;
        } catch (ConnectBadRequestException e) {
            throw new IllegalArgumentException(e);
        }
    }

    public void restartTask(String clusterId, String connectId, String name, int task) {
        try {
            this.kafkaModule
                .getConnectRestClient(clusterId)
                .get(connectId)
                .restartConnectorTask(name, task);
            auditModule.save(ConnectAuditEvent.restartTaskConnector(clusterId, connectId, name, task));
        } catch (ConnectBadRequestException e) {
            throw new IllegalArgumentException(e);
        }
    }

    public static Map<String, String> validConfigs(Map<String, String> configs, String transformsValue) {
        Map<String, String> list = configs
            .entrySet()
            .stream()
            .filter(config -> !config.getKey().equals("transforms-value"))
            .filter(config -> !config.getValue().isEmpty())
            .filter(config -> config.getKey().startsWith("configs["))
            .map(entry -> new AbstractMap.SimpleEntry<>(
                    entry.getKey().substring("configs[".length(), entry.getKey().length() - 1),
                    entry.getValue()
                )
            )
            .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));

        if (!transformsValue.trim().isEmpty()) {
            list.putAll(gson.fromJson(
                transformsValue,
                new TypeToken<HashMap<String, String>>() {
                }.getType()
            ));
        }

        return list;
    }

    private ConnectPlugin mapToConnectPlugin(ConnectorPluginInfo plugin, String clusterId, String connectId) {
        Map<String, String> config = ImmutableMap.of(
            "connector.class", plugin.getClassName(),
            "topics", "getPlugins"
        );
        return this.mapToConnectPlugin(plugin, clusterId, connectId, config);
    }

    private ConnectPlugin mapToConnectPlugin(ConnectorPluginInfo plugin, String clusterId, String connectId,
                                             Map<String, String> config) {
        String shortName = Iterables.getLast(Arrays.asList(plugin.getClassName().split("\\.")));
        ConnectorPluginValidation validation = this.kafkaModule
            .getConnectRestClient(clusterId)
            .get(connectId)
            .validateConnectorPluginConfig(shortName, config);
        return new ConnectPlugin(plugin, validation);
    }

    private String getShortClassName(String className) {
        String[] split = className.split("\\.");

        return split[split.length - 1];
    }
}
