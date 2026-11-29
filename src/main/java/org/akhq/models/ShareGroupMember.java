package org.akhq.models;

import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.ToString;
import org.apache.kafka.clients.admin.ShareMemberDescription;

import java.util.ArrayList;
import java.util.Comparator;

@ToString
@EqualsAndHashCode
@Getter
@NoArgsConstructor
public class ShareGroupMember {
    private String id;
    private String clientId;
    private String host;
    private final ArrayList<TopicPartition> assignments = new ArrayList<>();

    public ShareGroupMember(ShareMemberDescription description) {
        this.id = description.consumerId();
        this.clientId = description.clientId();
        this.host = description.host();

        for (org.apache.kafka.common.TopicPartition assignment : description.assignment().topicPartitions()) {
            this.assignments.add(new TopicPartition(assignment));
        }

        this.assignments.sort(Comparator
            .comparing(TopicPartition::getTopic)
            .thenComparingInt(TopicPartition::getPartition)
        );
    }
}
