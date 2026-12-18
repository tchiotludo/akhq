import React from 'react';
import Header from '../../Header';
import Joi from 'joi-browser';
import Form from '../../../components/Form/Form';
import { uriClusters, uriSchemaCreate } from '../../../utils/endpoints';
import { toast } from 'react-toastify';
import 'react-toastify/dist/ReactToastify.css';
import { withRouter } from '../../../utils/withRouter';

class SchemaCreate extends Form {
  state = {
    formData: {
      subject: '',
      compatibilityLevel: 'BACKWARD',
      schemaData: '',
      schemaType: 'AVRO'
    },
    compatibilityLevelSelect: [
      { _id: 'NONE', name: 'NONE' },
      { _id: 'BACKWARD', name: 'BACKWARD' },
      { _id: 'BACKWARD_TRANSITIVE', name: 'BACKWARD_TRANSITIVE' },
      { _id: 'FORWARD', name: 'FORWARD' },
      { _id: 'FORWARD_TRANSITIVE', name: 'FORWARD_TRANSITIVE' },
      { _id: 'FULL', name: 'FULL' },
      { _id: 'FULL_TRANSITIVE', name: 'FULL_TRANSITIVE' }
    ],
    schemaTypeSelect: [
      { _id: 'AVRO', name: 'AVRO' },
      { _id: 'JSON', name: 'JSON' },
      { _id: 'PROTOBUF', name: 'PROTOBUF' }
    ],
    errors: {}
  };

  componentDidMount() {
    this.loadSchemaRegistryTypes();
  }

  async loadSchemaRegistryTypes() {
    const { clusterId } = this.props.params;
    const allSchemaTypes = [
      { _id: 'AVRO', name: 'AVRO' },
      { _id: 'JSON', name: 'JSON' },
      { _id: 'PROTOBUF', name: 'PROTOBUF' }
    ];

    try {
      const response = await this.getApi(uriClusters());
      const cluster = response.data.find(item => item.id === clusterId);
      const schemaTypeSelect =
        cluster?.registryType === 'AZURE' ? [{ _id: 'AVRO', name: 'AVRO' }] : allSchemaTypes;

      this.setState({ schemaTypeSelect });
    } catch (error) {
      this.setState({ schemaTypeSelect: allSchemaTypes });
    }
  }

  schema = {
    subject: Joi.string().required().label('subject'),
    compatibilityLevel: Joi.string().label('Compatibility').required(),
    schemaType: Joi.string().label('SchemaType').required(),
    schemaData: Joi.string().label('SchemaData').required()
  };

  onCleanupChange = value => {
    let { formData } = { ...this.state };
    formData.compatibilityLevel = value;

    this.setState({ formData });
  };

  async doSubmit() {
    const { formData } = this.state;
    const { clusterId } = this.props.params;

    const schemaType = formData.schemaType;
    let schemaData;
    let references;

    if (formData.schemaType === 'PROTOBUF') {
      schemaData = formData.schemaData;
    } else {
      let parsedSchemaData;
      try {
        parsedSchemaData = JSON.parse(formData.schemaData);
      } catch (error) {
        this.setState({ errors: { schemaData: 'Schema must be valid JSON' } });
        return;
      }
      schemaData = parsedSchemaData.schema
        ? JSON.stringify(parsedSchemaData.schema)
        : formData.schemaData;
      references = parsedSchemaData.references || [];
    }

    const schema = {
      cluster: clusterId,
      subject: formData.subject,
      schema: schemaData,
      schemaType: schemaType,
      references: references,
      compatibilityLevel: formData.compatibilityLevel
    };

    this.postApi(uriSchemaCreate(clusterId), schema).then(() => {
      toast.success(`Schema '${formData.subject}' created`);
      this.props.router.navigate({ pathname: `/ui/${clusterId}/schema` });
    });
  }

  render() {
    const { compatibilityLevelSelect, schemaTypeSelect, formData } = this.state;
    return (
      <div>
        <form
          encType="multipart/form-data"
          className="khq-form khq-form-config"
          onSubmit={e => this.handleSubmit(e)}
        >
          <Header title="Create a schema" />
          {this.renderInput('subject', 'Subject', 'Subject')}

          {this.renderSelect(
            'compatibilityLevel',
            'Compatibility Level',
            compatibilityLevelSelect,
            value => {
              this.setState({ formData: { ...formData, compatibilityLevel: value.target.value } });
            },
            'col-sm-10'
          )}

          {this.renderSelect(
            'schemaType',
            'Schema Type',
            schemaTypeSelect,
            value => {
              this.setState({ formData: { ...formData, schemaType: value.target.value } });
            },
            'col-sm-10'
          )}

          {this.renderJSONInput('schemaData', 'Schema', value => {
            this.setState({
              formData: {
                ...formData,
                schemaData: value
              }
            });
          })}
          {this.renderButton('Create', undefined, undefined, 'submit')}
        </form>
      </div>
    );
  }
}

export default withRouter(SchemaCreate);
