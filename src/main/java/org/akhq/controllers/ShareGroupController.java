package org.akhq.controllers;

import io.micronaut.context.annotation.Value;
import io.micronaut.http.HttpRequest;
import io.micronaut.http.HttpResponse;
import io.micronaut.http.MediaType;
import io.micronaut.http.annotation.Body;
import io.micronaut.http.annotation.Controller;
import io.micronaut.http.annotation.Delete;
import io.micronaut.http.annotation.Get;
import io.micronaut.http.annotation.Post;
import io.swagger.v3.oas.annotations.Operation;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.akhq.configs.security.Role;
import org.akhq.models.AccessControl;
import org.akhq.models.ShareGroup;
import org.akhq.models.ShareGroupMember;
import org.akhq.models.TopicPartition;
import org.akhq.modules.AbstractKafkaWrapper;
import org.akhq.repositories.AccessControlListRepository;
import org.akhq.repositories.RecordRepository;
import org.akhq.repositories.ShareGroupRepository;
import org.akhq.security.annotation.AKHQSecured;
import org.akhq.utils.Pagination;
import org.akhq.utils.ResultPagedList;
import org.apache.kafka.common.resource.ResourceType;
import org.codehaus.httpcache4j.uri.URIBuilder;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.stream.Collectors;
import jakarta.inject.Inject;

/**
 * Share groups (KIP-932) use the CONSUMER_GROUP permissions: Kafka keeps share groups and consumer groups in the
 * same group id namespace, under the same GROUP ACL resource type.
 */
@AKHQSecured(resource = Role.Resource.CONSUMER_GROUP, action = Role.Action.READ)
@Controller("/api/{cluster}/share-group")
public class ShareGroupController extends AbstractController {
    private final AbstractKafkaWrapper kafkaWrapper;
    private final ShareGroupRepository shareGroupRepository;
    private final RecordRepository recordRepository;
    private final AccessControlListRepository aclRepository;

    @Value("${akhq.pagination.page-size}")
    private Integer pageSize;

    @Inject
    public ShareGroupController(
        AbstractKafkaWrapper kafkaWrapper,
        ShareGroupRepository shareGroupRepository,
        RecordRepository recordRepository,
        AccessControlListRepository aclRepository
    ) {
        this.kafkaWrapper = kafkaWrapper;
        this.shareGroupRepository = shareGroupRepository;
        this.recordRepository = recordRepository;
        this.aclRepository = aclRepository;
    }

    @Get
    @Operation(tags = {"share group"}, summary = "List all share groups")
    public ResultPagedList<ShareGroup> list(HttpRequest<?> request, String cluster, Optional<String> search, Optional<Integer> page) throws ExecutionException, InterruptedException {
        checkIfClusterAllowed(cluster);

        URIBuilder uri = URIBuilder.fromURI(request.getUri());
        Pagination pagination = new Pagination(pageSize, uri, page.orElse(1));

        return ResultPagedList.of(this.shareGroupRepository.list(cluster, pagination, search, buildUserBasedResourceFilters(cluster)));
    }

    @Get("{groupName}")
    @Operation(tags = {"share group"}, summary = "Retrieve a share group")
    public ShareGroup home(String cluster, String groupName) throws ExecutionException, InterruptedException {
        checkIfClusterAndResourceAllowed(cluster, groupName);

        return this.shareGroupRepository.findByName(cluster, groupName, buildUserBasedResourceFilters(cluster));
    }

    @Get("{groupName}/offsets")
    @Operation(tags = {"share group"}, summary = "Retrieve share group offsets")
    public List<TopicPartition.ShareGroupOffset> offsets(String cluster, String groupName) throws ExecutionException, InterruptedException {
        checkIfClusterAndResourceAllowed(cluster, groupName);

        return this.shareGroupRepository.findByName(cluster, groupName, buildUserBasedResourceFilters(cluster)).getOffsets();
    }

    @Get("{groupName}/members")
    @Operation(tags = {"share group"}, summary = "Retrieve share group members")
    public List<ShareGroupMember> members(String cluster, String groupName) throws ExecutionException, InterruptedException {
        checkIfClusterAndResourceAllowed(cluster, groupName);

        return this.shareGroupRepository.findByName(cluster, groupName, buildUserBasedResourceFilters(cluster)).getMembers();
    }

    @Get("{groupName}/acls")
    @Operation(tags = {"share group"}, summary = "Retrieve share group acls")
    public List<AccessControl> acls(String cluster, String groupName) throws ExecutionException, InterruptedException {
        checkIfClusterAndResourceAllowed(cluster, groupName);

        return aclRepository.findByResourceType(cluster, ResourceType.GROUP, groupName);
    }

    @AKHQSecured(resource = Role.Resource.CONSUMER_GROUP, action = Role.Action.UPDATE_OFFSET)
    @Post(value = "{groupName}/offsets", consumes = MediaType.APPLICATION_JSON)
    @Operation(tags = {"share group"}, summary = "Update share group offsets")
    public HttpResponse<?> updateOffsets(
        String cluster,
        String groupName,
        @Body List<OffsetsUpdate> offsets
    ) throws ExecutionException {
        checkIfClusterAndResourceAllowed(cluster, groupName);
        offsets.forEach(offset ->
            checkIfClusterAndResourceAllowed(cluster, offset.getTopic(), Role.Resource.TOPIC, Role.Action.READ));

        Map<org.apache.kafka.common.TopicPartition, Long> partitionOffsets = toPartitionOffsets(offsets);

        // Kafka creates the share group if it does not exist
        this.shareGroupRepository.checkExists(cluster, groupName, buildUserBasedResourceFilters(cluster));

        this.kafkaWrapper.alterShareGroupOffsets(cluster, groupName, partitionOffsets);

        return HttpResponse.noContent();
    }

    @AKHQSecured(resource = Role.Resource.CONSUMER_GROUP, action = Role.Action.UPDATE_OFFSET)
    @Get("{groupName}/offsets/start")
    @Operation(tags = {"share group"}, summary = "Retrieve share group offsets by timestamp")
    public List<RecordRepository.TimeOffset> offsetsStart(String cluster, String groupName, Instant timestamp) throws ExecutionException, InterruptedException {
        checkIfClusterAndResourceAllowed(cluster, groupName);

        ShareGroup group = this.shareGroupRepository.findByName(cluster, groupName, buildUserBasedResourceFilters(cluster));

        Map<TopicPartition, Long> offsets = new HashMap<>();
        this.recordRepository.getOffsetForTime(
            cluster,
            group.getOffsets().stream().map(TopicPartition::new).collect(Collectors.toList()),
            timestamp.toEpochMilli()
        ).forEach(offset -> offsets.put(new TopicPartition(offset.getTopic(), offset.getPartition()), offset.getOffset()));

        // No record after the timestamp: start from the end of the partition, or leave it out if the end is unknown
        return group.getOffsets().stream()
            .filter(offset -> offsets.containsKey(new TopicPartition(offset)) || offset.getLastOffset().isPresent())
            .map(offset -> new RecordRepository.TimeOffset(
                offset.getTopic(),
                offset.getPartition(),
                offsets.containsKey(new TopicPartition(offset)) ? offsets.get(new TopicPartition(offset)) : offset.getLastOffset().get()
            ))
            .collect(Collectors.toList());
    }

    @AKHQSecured(resource = Role.Resource.CONSUMER_GROUP, action = Role.Action.DELETE_OFFSET)
    @Delete("{groupName}/topic/{topicName}")
    @Operation(tags = {"share group"}, summary = "Delete share group offsets for the given topic")
    public HttpResponse<?> deleteOffsets(String cluster, String groupName, String topicName) throws ExecutionException {
        checkIfClusterAndResourceAllowed(cluster, groupName);
        checkIfClusterAndResourceAllowed(cluster, topicName, Role.Resource.TOPIC, Role.Action.READ);

        this.shareGroupRepository.checkExists(cluster, groupName, buildUserBasedResourceFilters(cluster));

        this.kafkaWrapper.deleteShareGroupOffsets(cluster, groupName, topicName);

        return HttpResponse.noContent();
    }

    @AKHQSecured(resource = Role.Resource.CONSUMER_GROUP, action = Role.Action.DELETE)
    @Delete("{groupName}")
    @Operation(tags = {"share group"}, summary = "Delete a share group")
    public HttpResponse<?> delete(String cluster, String groupName) throws ExecutionException {
        checkIfClusterAndResourceAllowed(cluster, groupName);

        // Kafka deletes a group of any type with this id, so make sure it is a share group
        this.shareGroupRepository.checkExists(cluster, groupName, buildUserBasedResourceFilters(cluster));

        this.kafkaWrapper.deleteShareGroup(cluster, groupName);

        return HttpResponse.noContent();
    }

    private static Map<org.apache.kafka.common.TopicPartition, Long> toPartitionOffsets(List<OffsetsUpdate> offsets) {
        if (offsets.isEmpty()) {
            throw new IllegalArgumentException("No offsets to update");
        }

        Map<org.apache.kafka.common.TopicPartition, Long> partitionOffsets = new HashMap<>();
        for (OffsetsUpdate offset : offsets) {
            if (offset.getTopic() == null || offset.getTopic().isBlank()
                || offset.getPartition() == null || offset.getPartition() < 0
                || offset.getOffset() == null || offset.getOffset() < 0) {
                throw new IllegalArgumentException("Invalid offset " + offset.getOffset() + " for topic " + offset.getTopic() + " partition " + offset.getPartition());
            }

            org.apache.kafka.common.TopicPartition partition = new org.apache.kafka.common.TopicPartition(offset.getTopic(), offset.getPartition());
            if (partitionOffsets.put(partition, offset.getOffset()) != null) {
                throw new IllegalArgumentException("Duplicate offset for topic " + offset.getTopic() + " partition " + offset.getPartition());
            }
        }

        return partitionOffsets;
    }

    @NoArgsConstructor
    @AllArgsConstructor
    @Getter
    public static class OffsetsUpdate {
        private String topic;
        private Integer partition;
        private Long offset;
    }
}
