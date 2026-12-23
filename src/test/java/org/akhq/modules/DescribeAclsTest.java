package org.akhq.modules;

import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.DescribeAclsResult;
import org.apache.kafka.common.acl.AclBinding;
import org.apache.kafka.common.acl.AclBindingFilter;
import org.apache.kafka.common.errors.ApiException;
import org.apache.kafka.common.errors.ClusterAuthorizationException;
import org.apache.kafka.common.errors.SecurityDisabledException;
import org.apache.kafka.common.errors.TimeoutException;
import org.apache.kafka.common.internals.KafkaFutureImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Collection;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DescribeAclsTest {
    @Mock
    private KafkaModule kafkaModule;

    @Mock
    private AdminClient adminClient;

    @Mock
    private DescribeAclsResult result;

    @InjectMocks
    private KafkaWrapperRequestScope kafkaWrapper;

    private final KafkaFutureImpl<Collection<AclBinding>> acls = new KafkaFutureImpl<>();

    @BeforeEach
    void before() {
        when(kafkaModule.getAdminClient("test")).thenReturn(adminClient);
        when(adminClient.describeAcls(AclBindingFilter.ANY)).thenReturn(result);
        when(result.values()).thenReturn(acls);
    }

    static Stream<ApiException> aclsNotAvailable() {
        return Stream.of(
            new SecurityDisabledException("No Authorizer is configured on the broker"),
            new ClusterAuthorizationException("Cluster authorization failed.")
        );
    }

    @ParameterizedTest
    @MethodSource("aclsNotAvailable")
    void emptyWhenAclsAreNotAvailable(ApiException exception) throws Exception {
        acls.completeExceptionally(exception);

        assertEquals(List.of(), kafkaWrapper.describeAcls("test", AclBindingFilter.ANY));
    }

    @Test
    void otherErrorsAreKept() {
        TimeoutException exception = new TimeoutException("Timed out waiting for a node assignment.");
        acls.completeExceptionally(exception);

        assertEquals(exception, assertThrows(TimeoutException.class, () -> kafkaWrapper.describeAcls("test", AclBindingFilter.ANY)));
    }
}
