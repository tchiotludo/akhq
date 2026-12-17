package org.akhq.models;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.apache.kafka.clients.admin.ShareGroupDescription;
import org.apache.kafka.clients.admin.ShareMemberDescription;
import org.apache.kafka.clients.admin.SharePartitionOffsetInfo;
import org.apache.kafka.common.GroupState;

import java.util.*;
import java.util.stream.Collectors;

@ToString
@EqualsAndHashCode
@Getter
@Setter
@NoArgsConstructor
public class ShareGroup {
    private String id;
    private GroupState state;
    private Node coordinator;
    private ArrayList<ShareGroupMember> members = new ArrayList<>();
    private ArrayList<TopicPartition.ShareGroupOffset> offsets = new ArrayList<>();

    @JsonIgnore
    public ShareGroup(
        ShareGroupDescription groupDescription,
        Map<org.apache.kafka.common.TopicPartition, SharePartitionOffsetInfo> groupOffsets,
        Map<String, List<Partition.Offsets>> topicsOffsets
    ) {
        this.id = groupDescription.groupId();
        this.state = groupDescription.groupState();
        this.coordinator = new Node(groupDescription.coordinator());

        for (ShareMemberDescription member : groupDescription.members()) {
            this.members.add(new ShareGroupMember(member));
        }

        for (Map.Entry<org.apache.kafka.common.TopicPartition, SharePartitionOffsetInfo> offset : groupOffsets.entrySet()) {
            Partition.Offsets partitionOffsets = topicsOffsets.getOrDefault(offset.getKey().topic(), Collections.emptyList())
                .stream()
                .filter(item -> item.getPartition() == offset.getKey().partition())
                .findFirst()
                .orElse(null);

            this.offsets.add(new TopicPartition.ShareGroupOffset(offset.getKey(), offset.getValue(), partitionOffsets));
        }

        this.offsets.sort(Comparator
            .comparing(TopicPartition::getTopic)
            .thenComparingInt(TopicPartition::getPartition)
        );
    }

    public List<String> getTopics() {
        return this.offsets.stream()
            .map(TopicPartition::getTopic)
            .distinct()
            .sorted(String::compareToIgnoreCase)
            .collect(Collectors.toList());
    }
}
