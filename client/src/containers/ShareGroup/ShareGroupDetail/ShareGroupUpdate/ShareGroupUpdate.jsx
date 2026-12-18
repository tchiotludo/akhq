import React from 'react';
import Header from '../../../Header/Header';
import Form from '../../../../components/Form/Form';
import Dropdown from 'react-bootstrap/Dropdown';
import DatePicker from '../../../../components/DatePicker';
import { formatDateTime, groupedTopicOffset } from '../../../../utils/converters';
import Joi from 'joi-browser';
import {
  uriShareGroup,
  uriShareGroupOffsetsByTimestamp,
  uriShareGroupUpdate
} from '../../../../utils/endpoints';
import { toast } from 'react-toastify';
import 'react-toastify/dist/ReactToastify.css';
import { withRouter } from '../../../../utils/withRouter';
import { format } from 'date-fns';

// Form fields are named "<topic>-<partition>"; topic names can contain "-"
const splitName = name => {
  const index = name.lastIndexOf('-');
  return { topic: name.substring(0, index), partition: Number(name.substring(index + 1)) };
};

class ShareGroupUpdate extends Form {
  state = {
    clusterId: '',
    shareGroupId: '',
    hasMembers: false,
    timestamp: '',
    topicOffset: {},
    firstOffsets: {},
    lastOffsets: {},
    formData: {},
    checked: {},
    errors: {}
  };

  schema = {};

  componentDidMount() {
    const { clusterId, shareGroupId } = this.props.params;

    this.setState({ clusterId, shareGroupId }, () => {
      this.getShareGroup();
    });
  }

  async getShareGroup() {
    const { clusterId, shareGroupId } = this.state;

    const response = await this.getApi(uriShareGroup(clusterId, shareGroupId));
    const group = response.data;

    this.setState(
      {
        hasMembers: (group.members || []).length > 0,
        topicOffset: groupedTopicOffset(group.offsets)
      },
      () => this.createValidationSchema()
    );
  }

  async getOffsetsByTimestamp(timestamp) {
    const { clusterId, shareGroupId } = this.state;

    const date = formatDateTime(
      {
        year: timestamp.getFullYear(),
        monthValue: timestamp.getMonth(),
        dayOfMonth: timestamp.getDate(),
        hour: timestamp.getHours(),
        minute: timestamp.getMinutes(),
        second: timestamp.getSeconds(),
        milli: timestamp.getMilliseconds()
      },
      "yyyy-MM-dd'T'HH:mm:ss.SSSxxx"
    );

    const response = await this.getApi(
      uriShareGroupOffsetsByTimestamp(clusterId, shareGroupId, date)
    );
    const formData = { ...this.state.formData };
    response.data.forEach(offset => {
      formData[`${offset.topic}-${offset.partition}`] = String(offset.offset);
    });

    this.setState({ formData, errors: {} });
  }

  createValidationSchema = () => {
    const { topicOffset } = this.state;
    const formData = {};
    const firstOffsets = {};
    const lastOffsets = {};
    const checked = {};

    Object.keys(topicOffset).forEach(topicId => {
      checked[topicId] = false;
      topicOffset[topicId].forEach(offset => {
        const name = `${topicId}-${offset.partition}`;
        // Empty means "leave this partition as it is"
        this.schema[name] = Joi.number()
          .integer()
          .min(offset.firstOffset || 0)
          .max(offset.lastOffset || 0)
          .allow('')
          .label(`Partition ${offset.partition} offset`);
        formData[name] =
          offset.startOffset === undefined || offset.startOffset === null
            ? ''
            : String(offset.startOffset);
        firstOffsets[name] = offset.firstOffset || 0;
        lastOffsets[name] = offset.lastOffset || 0;
      });
    });

    this.setState({ formData, firstOffsets, lastOffsets, checked });
  };

  // Only the checked topics are sent, so only they need to be valid
  validate = () => {
    const { formData, checked } = this.state;
    const names = Object.keys(this.schema).filter(name => checked[splitName(name).topic]);
    const data = Object.fromEntries(names.map(name => [name, formData[name]]));
    const schema = Object.fromEntries(names.map(name => [name, this.schema[name]]));

    const { error } = Joi.validate(data, schema);
    if (!error) return null;

    const errors = {};
    for (let item of error.details) {
      errors[item.path[0]] = item.message;
    }
    return errors;
  };

  resetTo = offsets => {
    const formData = { ...this.state.formData };

    Object.keys(formData).forEach(name => {
      formData[name] = String(offsets[name]);
    });

    this.setState({ formData, errors: {} });
  };

  checkAll = value => {
    const checked = { ...this.state.checked };

    Object.keys(checked).forEach(topicId => {
      checked[topicId] = value;
    });

    this.setState({ checked });
  };

  createSubmitBody = (formData, checked) => {
    return Object.keys(formData)
      .filter(name => formData[name] !== '')
      .map(name => ({ ...splitName(name), offset: Number(formData[name]) }))
      .filter(offset => checked[offset.topic] === true);
  };

  async doSubmit() {
    const { clusterId, shareGroupId, formData, checked } = this.state;
    const body = this.createSubmitBody(formData, checked);

    if (body.length > 0) {
      try {
        await this.postApi(uriShareGroupUpdate(clusterId, shareGroupId), body);
      } catch (e) {
        // Kafka's error is already shown as a toast
        return;
      }
      toast.success(`Offsets for '${shareGroupId}' updated successfully.`);
      this.getShareGroup();
    } else {
      toast.error('Unable to perform operation, no offsets to update in the checked topics.');
    }
  }

  checkTopic = event => {
    const checked = { ...this.state.checked };
    checked[event.target.value] = event.target.checked;

    this.setState({ checked });
  };

  renderTopicOffset = () => {
    const { topicOffset, checked } = this.state;

    return Object.keys(topicOffset).map(topicId => (
      <fieldset id={`fieldset-${topicId}`} key={topicId}>
        <legend id={`legend-${topicId}`}>
          <input
            type="checkbox"
            value={topicId}
            checked={checked[topicId] || false}
            onChange={this.checkTopic}
          />{' '}
          {topicId}
        </legend>
        {this.renderPartitionInputs(topicOffset[topicId], topicId, !checked[topicId])}
      </fieldset>
    ));
  };

  renderPartitionInputs = (offsets, topicId, disabled) => {
    return offsets.map(offset => {
      const name = `${topicId}-${offset.partition}`;

      return (
        <div className="form-group row" key={name}>
          <div className="col-sm-10 partition-input">
            <span id={`${name}-input`}>
              {this.renderInput(
                name,
                `Partition: ${offset.partition}`,
                'Not started',
                'number',
                true,
                '',
                'partition-input-div',
                { disabled }
              )}
            </span>
          </div>
        </div>
      );
    });
  };

  renderResetButton = () => {
    const { timestamp } = this.state;

    return (
      <span>
        <div
          className="btn btn-secondary"
          type="button"
          style={{ marginRight: '0.5rem' }}
          onClick={() => this.checkAll(true)}
        >
          Check all
        </div>
        <div
          className="btn btn-secondary"
          type="button"
          style={{ marginRight: '0.5rem' }}
          onClick={() => this.checkAll(false)}
        >
          Uncheck all
        </div>
        <div
          className="btn btn-secondary"
          type="button"
          style={{ marginRight: '0.5rem' }}
          onClick={() => this.resetTo(this.state.firstOffsets)}
        >
          Reset to first offsets
        </div>
        <div
          className="btn btn-secondary"
          type="button"
          style={{ marginRight: '0.5rem' }}
          onClick={() => this.resetTo(this.state.lastOffsets)}
        >
          Reset to last offsets
        </div>
        <div
          className="btn btn-secondary"
          type="button"
          style={{ marginRight: '0.5rem', padding: 0 }}
        >
          <Dropdown>
            <Dropdown.Toggle className="btn dropdown-toggle btn-secondary">
              Filter Timestamp {format(new Date(), 'z')}
            </Dropdown.Toggle>
            <Dropdown.Menu>
              <div>
                <DatePicker
                  showDateTimeInput
                  showTimeSelect
                  value={timestamp}
                  label={''}
                  onChange={value => {
                    if (!(value instanceof Date)) return;
                    this.setState({ timestamp: value }, () => this.getOffsetsByTimestamp(value));
                  }}
                />
              </div>
            </Dropdown.Menu>
          </Dropdown>
        </div>
      </span>
    );
  };

  render() {
    const { shareGroupId, hasMembers } = this.state;

    return (
      <div>
        <Header title={`Update offsets: ${shareGroupId}`} />
        {hasMembers && (
          <div className="alert alert-warning" role="alert">
            This share group has active members: Kafka only accepts offset changes once they are
            stopped.
          </div>
        )}
        <form className="khq-form khq-update-consumer-group-offsets" onSubmit={this.handleSubmit}>
          {this.renderTopicOffset()}
          {this.renderButton(
            'Update',
            this.handleSubmit,
            undefined,
            'submit',
            this.renderResetButton()
          )}
        </form>
      </div>
    );
  }
}

export { ShareGroupUpdate };
export default withRouter(ShareGroupUpdate);
