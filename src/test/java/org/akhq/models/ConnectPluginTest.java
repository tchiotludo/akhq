package org.akhq.models;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.akhq.clients.connect.dto.ConnectorPluginInfo;
import org.akhq.clients.connect.dto.ConnectorPluginValidation;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

class ConnectPluginTest {
    @Test
    void shouldKeepConfigsWithoutDefinition() throws IOException {
        ConnectorPluginValidation validation = new ObjectMapper().readValue("""
            {
              "name": "org.apache.kafka.connect.file.FileStreamSinkConnector",
              "error_count": 0,
              "configs": [
                {
                  "definition": {
                    "name": "tasks.max",
                    "type": "INT",
                    "required": false,
                    "default_value": "1",
                    "importance": "HIGH",
                    "documentation": "Maximum number of tasks to use for this connector.",
                    "group": "Common",
                    "width": "SHORT",
                    "display_name": "Tasks max",
                    "dependents": [],
                    "order": 3
                  },
                  "value": {"name": "tasks.max", "value": "1", "recommended_values": [], "errors": [], "visible": true}
                },
                {
                  "definition": null,
                  "value": {"name": "consumer.override.group.id", "value": "my-group", "recommended_values": [], "errors": [], "visible": true}
                }
              ]
            }
            """, ConnectorPluginValidation.class);

        ConnectPlugin plugin = new ConnectPlugin(new ConnectorPluginInfo(), validation);

        assertEquals("Tasks max", definition(plugin, "tasks.max").getDisplayName());

        ConnectPlugin.Definition override = definition(plugin, "consumer.override.group.id");
        assertEquals("Others", override.getGroup());
        assertFalse(override.isRequired());
        assertNull(override.getDisplayName());
    }

    private static ConnectPlugin.Definition definition(ConnectPlugin plugin, String name) {
        return plugin.getDefinitions()
            .stream()
            .filter(definition -> definition.getName().equals(name))
            .findFirst()
            .orElseThrow();
    }
}
