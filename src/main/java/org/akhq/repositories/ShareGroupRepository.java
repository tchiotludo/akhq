package org.akhq.repositories;

import org.akhq.models.Partition;
import org.akhq.models.ShareGroup;
import org.akhq.modules.AbstractKafkaWrapper;
import org.akhq.utils.PagedList;
import org.akhq.utils.Pagination;
import org.apache.kafka.clients.admin.GroupListing;
import org.apache.kafka.clients.admin.ShareGroupDescription;
import org.apache.kafka.clients.admin.SharePartitionOffsetInfo;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.errors.ApiException;
import org.apache.kafka.common.errors.GroupIdNotFoundException;

import jakarta.inject.Inject;
import jakarta.inject.Singleton;

import java.util.*;
import java.util.concurrent.ExecutionException;
import java.util.stream.Collectors;

@Singleton
public class ShareGroupRepository extends AbstractRepository {
    @Inject
    AbstractKafkaWrapper kafkaWrapper;

    public PagedList<ShareGroup> list(String clusterId, Pagination pagination, Optional<String> search, List<String> filters) throws ExecutionException, InterruptedException {
        return PagedList.of(all(clusterId, search, filters), pagination, groupsList -> this.findByName(clusterId, groupsList, filters));
    }

    public List<String> all(String clusterId, Optional<String> search, List<String> filters) {
        try {
            return kafkaWrapper.listShareGroups(clusterId).stream()
                .map(GroupListing::groupId)
                .filter(groupId -> isSearchMatch(search, groupId) && isMatchRegex(filters, groupId))
                .sorted(String::compareToIgnoreCase)
                .collect(Collectors.toList());
        } catch (ExecutionException e) {
            throw new RuntimeException(e);
        }
    }

    public ShareGroup findByName(String clusterId, String name, List<String> filters) throws ExecutionException, InterruptedException {
        Optional<ShareGroup> shareGroup = Optional.empty();
        if (isMatchRegex(filters, name)) {
            shareGroup = this.findByName(clusterId, Collections.singletonList(name), filters).stream().findFirst();
        }
        // Kafka's exception for an unknown group, so the API answers 409 instead of 500
        return shareGroup.orElseThrow(() -> new GroupIdNotFoundException("Share group " + name + " not found."));
    }

    /**
     * Fails like findByName when the group does not exist or is not a share group, without reading any offsets.
     */
    public void checkExists(String clusterId, String name, List<String> filters) throws ExecutionException {
        if (!isMatchRegex(filters, name) || !kafkaWrapper.describeShareGroups(clusterId, List.of(name)).containsKey(name)) {
            throw new GroupIdNotFoundException("Share group " + name + " not found.");
        }
    }

    /**
     * Find all the share groups matching the list of names, with their active members and share-partition start offsets.
     * Kafka computes the lag; topic offsets only add the first and last offset of each partition.
     *
     * @param clusterId cluster id
     * @param groups list of share group names
     * @param filters security filters applied to the user
     * @return list of share groups
     */
    public List<ShareGroup> findByName(String clusterId, List<String> groups, List<String> filters) throws ExecutionException, InterruptedException {
        List<String> filteredShareGroups = groups.stream()
            .filter(t -> isMatchRegex(filters, t))
            .collect(Collectors.toList());

        Map<String, ShareGroupDescription> descriptions = kafkaWrapper.describeShareGroups(clusterId, filteredShareGroups);
        Map<String, Map<TopicPartition, SharePartitionOffsetInfo>> offsets = kafkaWrapper.shareGroupsOffsets(
            clusterId,
            new ArrayList<>(descriptions.keySet())
        );

        Map<String, List<Partition.Offsets>> topicsOffsets = topicsOffsets(clusterId, offsets.values().stream()
            .flatMap(groupOffsets -> groupOffsets.keySet().stream())
            .map(TopicPartition::topic)
            .distinct()
            .collect(Collectors.toList()));

        return descriptions.values().stream()
            .map(description -> new ShareGroup(
                description,
                offsets.getOrDefault(description.groupId(), Collections.emptyMap()),
                topicsOffsets
            ))
            .sorted(Comparator.comparing(ShareGroup::getId))
            .collect(Collectors.toList());
    }

    private Map<String, List<Partition.Offsets>> topicsOffsets(String clusterId, List<String> topics) throws ExecutionException, InterruptedException {
        try {
            return kafkaWrapper.describeTopicsOffsets(clusterId, topics);
        } catch (RuntimeException e) {
            // First and last offsets are optional: a topic that can't be described must not hide the group.
            // Kafka errors arrive wrapped by Logger.call.
            if (!(e instanceof ApiException) && !(e.getCause() instanceof ApiException)) {
                throw e;
            }
            return Collections.emptyMap();
        }
    }
}
