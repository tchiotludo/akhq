package org.akhq.models.audit;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

@EqualsAndHashCode(callSuper = true)
@AllArgsConstructor
@NoArgsConstructor
@Data
public class ShareGroupAuditEvent extends AuditEvent {

    private ActionType actionType;
    private String clusterId;
    private String shareGroupName;
    private String topic;

    public static ShareGroupAuditEvent updateOffsets(String clusterId, String topicName, String shareGroupName) {
        return new ShareGroupAuditEvent(ActionType.SHARE_GROUP_UPDATE_OFFSETS, clusterId, shareGroupName, topicName);
    }

    public static ShareGroupAuditEvent deleteGroup(String clusterId, String shareGroupName) {
        return new ShareGroupAuditEvent(ActionType.SHARE_GROUP_DELETE, clusterId, shareGroupName, null);
    }

    public static ShareGroupAuditEvent deleteGroupOffsets(String clusterId, String shareGroupName, String topicName) {
        return new ShareGroupAuditEvent(ActionType.SHARE_GROUP_DELETE_OFFSETS, clusterId, shareGroupName, topicName);
    }

    @Override
    public String getType() {
        return "SHARE_GROUP";
    }
}
