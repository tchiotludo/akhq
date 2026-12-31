# Azure Schema Registry

AKHQ supports publishing and consuming Avro messages on Azure Event Hubs using the
[Azure Schema Registry](https://learn.microsoft.com/en-us/azure/event-hubs/schema-registry-overview).

The implementation supports Avro values only. JSON and Protobuf schemas are not supported for this registry type. The
AKHQ schema page can create and update Azure Avro schema versions when the user has the `SCHEMA/CREATE` or
`SCHEMA/UPDATE` permission.
Azure Event Hubs does not use a Confluent wire-format prefix, and the record key does not carry schema information.

## Publication flow

The value selected in the existing AKHQ produce form is the schema subject/name, not the Azure schema id. For Azure
Event Hubs, AKHQ resolves the subject equal to the topic name in the configured schema group and retrieves its latest
version. It then:

1. converts the JSON value entered in AKHQ into Avro binary using the retrieved schema;
2. sends the raw Avro binary as the Kafka value;
3. removes any user-supplied `content-type` header;
4. adds `content-type: avro/binary+<azureSchemaId>`, where `<azureSchemaId>` is the GUID returned by Azure Schema
  Registry;
5. publishes the record to the Event Hub through its Kafka endpoint.

The `azureSchemaId` is never replaced by the visual subject/name. This is the identifier used by Azure to deserialize
the message later. No Confluent magic byte or four-byte numeric schema id is added to the payload.

Azure key schemas are deliberately rejected. A plain key can still be entered when the Event Hub use case requires
one, but AKHQ does not serialize that key with an Azure schema.

## Configuration

* `type`: must be set to `azure`
* `url`: the fully qualified namespace of your Event Hub / Schema Registry (e.g. `my-eventhub.servicebus.windows.net`).
  The `.servicebus.windows.net` suffix is appended automatically if not already present.
* `properties.schema.group`: the name of the schema group in Azure Schema Registry that contains the schemas for this
  cluster.

Authentication against the Azure Schema Registry is done using the
[`DefaultAzureCredential`](https://learn.microsoft.com/en-us/java/api/overview/azure/identity-readme) chain provided
by the Azure Identity SDK (environment variables, managed identity, Azure CLI, etc.). It reuses the same credential
chain as the [Azure Event Hub OAuth2 broker authentication](../brokers.md#oauth2-authentication-for-azure-event-hub).

```yaml
akhq:
  connections:
    azure-eventhub:
      properties:
        bootstrap.servers: "my-eventhub.servicebus.windows.net:9093"
        security.protocol: SASL_SSL
        sasl.mechanism: OAUTHBEARER
        sasl.jaas.config: >
          org.apache.kafka.common.security.oauthbearer.OAuthBearerLoginModule required
          oauth.scope="kafka-cluster";
        sasl.login.callback.handler.class: "org.akhq.azure.KafkaOAuth2AuthenticateCallbackHandler"
        ssl.endpoint.identification.algorithm: https
      schema-registry:
        type: "azure"
        url: "my-eventhub.servicebus.windows.net"
        properties:
          schema.group: "my-schema-group"
```

The client used to connect to the Azure Schema Registry is authenticated the same way as the Kafka connection
(`DefaultAzureCredentialBuilder`), so no additional `basic-auth-username` / `basic-auth-password` is required or
supported for this registry type.

For Azure Event Hubs connections, AKHQ defaults Kafka clients to
`metadata.cluster.check.enable=false`. Kafka 4.4.0 introduced the KIP-1242 cluster check, which sends cluster and node
identifiers in follow-up `ApiVersions` requests. Event Hubs currently closes these connections, preventing producers
from reaching the partition leader. AKHQ applies the workaround to producer, consumer, and admin clients; an explicit
connection property can override the default if the Event Hubs endpoint supports this check.

Schema deletion remains available from the AKHQ schema page when the user has the `SCHEMA/DELETE` permission. Azure
schema and schema-version deletion use the Azure Schema Registry REST API.

