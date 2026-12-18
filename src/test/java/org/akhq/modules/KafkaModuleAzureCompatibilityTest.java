package org.akhq.modules;

import org.akhq.configs.Connection;
import org.akhq.configs.SchemaRegistryType;
import org.apache.kafka.clients.CommonClientConfigs;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class KafkaModuleAzureCompatibilityTest {
    private static final String CLUSTER_ID = "azure";
    private static final String CHECK_CONFIG = CommonClientConfigs.METADATA_CLUSTER_CHECK_ENABLE_CONFIG;

    @Test
    void disablesClusterCheckForAllAzureClientTypes() throws Exception {
        KafkaModule module = module(SchemaRegistryType.AZURE, Map.of());

        for (String methodName : List.of("getConsumerProperties", "getProducerProperties", "getAdminProperties")) {
            assertEquals(Boolean.FALSE, properties(module, methodName).get(CHECK_CONFIG), methodName);
        }
    }

    @Test
    void preservesAnExplicitAzureOverride() throws Exception {
        KafkaModule module = module(SchemaRegistryType.AZURE, Map.of(CHECK_CONFIG, "true"));

        for (String methodName : List.of("getConsumerProperties", "getProducerProperties", "getAdminProperties")) {
            assertEquals("true", properties(module, methodName).get(CHECK_CONFIG), methodName);
        }
    }

    @Test
    void leavesNonAzureClientsUnchanged() throws Exception {
        KafkaModule module = module(SchemaRegistryType.CONFLUENT, Map.of());

        for (String methodName : List.of("getConsumerProperties", "getProducerProperties", "getAdminProperties")) {
            assertNull(properties(module, methodName).get(CHECK_CONFIG), methodName);
        }
    }

    private static KafkaModule module(SchemaRegistryType registryType, Map<String, String> properties) throws Exception {
        KafkaModule module = new KafkaModule();
        Connection connection = mock(Connection.class);
        Connection.SchemaRegistry schemaRegistry = mock(Connection.SchemaRegistry.class);
        when(connection.getName()).thenReturn(CLUSTER_ID);
        when(connection.getProperties()).thenReturn(properties);
        when(connection.getSchemaRegistry()).thenReturn(schemaRegistry);
        when(schemaRegistry.getType()).thenReturn(registryType);

        setField(module, "connections", List.of(connection));
        setField(module, "defaults", List.of());
        return module;
    }

    private static Properties properties(KafkaModule module, String methodName) throws Exception {
        Method method = KafkaModule.class.getDeclaredMethod(methodName, String.class);
        method.setAccessible(true);
        return (Properties) method.invoke(module, CLUSTER_ID);
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }
}
