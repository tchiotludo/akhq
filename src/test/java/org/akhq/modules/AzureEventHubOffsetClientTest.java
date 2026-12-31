package org.akhq.modules;

import com.azure.messaging.eventhubs.PartitionProperties;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AzureEventHubOffsetClientTest {
    @Test
    void mapsEmptyAzurePartitionToZeroOffsets() {
        PartitionProperties properties = mock(PartitionProperties.class);
        when(properties.isEmpty()).thenReturn(true);

        var offsets = AzureEventHubOffsetClient.toOffsets(2, properties);

        assertEquals(2, offsets.getPartition());
        assertEquals(0L, offsets.getFirstOffset());
        assertEquals(0L, offsets.getLastOffset());
    }

    @Test
    void mapsAzureSequenceBoundsToExclusiveEndOffset() {
        PartitionProperties properties = mock(PartitionProperties.class);
        when(properties.isEmpty()).thenReturn(false);
        when(properties.getBeginningSequenceNumber()).thenReturn(7L);
        when(properties.getLastEnqueuedSequenceNumber()).thenReturn(11L);

        var offsets = AzureEventHubOffsetClient.toOffsets(2, properties);

        assertEquals(7L, offsets.getFirstOffset());
        assertEquals(12L, offsets.getLastOffset());
    }
}
