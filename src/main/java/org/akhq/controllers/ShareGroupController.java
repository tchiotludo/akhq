package org.akhq.controllers;

import io.micronaut.context.annotation.Value;
import io.micronaut.http.HttpRequest;
import io.micronaut.http.annotation.Controller;
import io.micronaut.http.annotation.Get;
import io.swagger.v3.oas.annotations.Operation;
import org.akhq.configs.security.Role;
import org.akhq.models.AccessControl;
import org.akhq.models.ShareGroup;
import org.akhq.models.ShareGroupMember;
import org.akhq.models.TopicPartition;
import org.akhq.repositories.AccessControlListRepository;
import org.akhq.repositories.ShareGroupRepository;
import org.akhq.security.annotation.AKHQSecured;
import org.akhq.utils.Pagination;
import org.akhq.utils.ResultPagedList;
import org.apache.kafka.common.resource.ResourceType;
import org.codehaus.httpcache4j.uri.URIBuilder;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import jakarta.inject.Inject;

/**
 * Share groups (KIP-932) use the CONSUMER_GROUP permissions: Kafka keeps share groups and consumer groups in the
 * same group id namespace, under the same GROUP ACL resource type.
 */
@AKHQSecured(resource = Role.Resource.CONSUMER_GROUP, action = Role.Action.READ)
@Controller("/api/{cluster}/share-group")
public class ShareGroupController extends AbstractController {
    private final ShareGroupRepository shareGroupRepository;
    private final AccessControlListRepository aclRepository;

    @Value("${akhq.pagination.page-size}")
    private Integer pageSize;

    @Inject
    public ShareGroupController(
        ShareGroupRepository shareGroupRepository,
        AccessControlListRepository aclRepository
    ) {
        this.shareGroupRepository = shareGroupRepository;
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
    public ShareGroup home(String cluster, String groupName) throws ExecutionException {
        checkIfClusterAndResourceAllowed(cluster, groupName);

        return this.shareGroupRepository.findByName(cluster, groupName, buildUserBasedResourceFilters(cluster));
    }

    @Get("{groupName}/offsets")
    @Operation(tags = {"share group"}, summary = "Retrieve share group offsets")
    public List<TopicPartition.ShareGroupOffset> offsets(String cluster, String groupName) throws ExecutionException {
        checkIfClusterAndResourceAllowed(cluster, groupName);

        return this.shareGroupRepository.findByName(cluster, groupName, buildUserBasedResourceFilters(cluster)).getOffsets();
    }

    @Get("{groupName}/members")
    @Operation(tags = {"share group"}, summary = "Retrieve share group members")
    public List<ShareGroupMember> members(String cluster, String groupName) throws ExecutionException {
        checkIfClusterAndResourceAllowed(cluster, groupName);

        return this.shareGroupRepository.findByName(cluster, groupName, buildUserBasedResourceFilters(cluster)).getMembers();
    }

    @Get("{groupName}/acls")
    @Operation(tags = {"share group"}, summary = "Retrieve share group acls")
    public List<AccessControl> acls(String cluster, String groupName) throws ExecutionException, InterruptedException {
        checkIfClusterAndResourceAllowed(cluster, groupName);

        return aclRepository.findByResourceType(cluster, ResourceType.GROUP, groupName);
    }
}
