import { describe, expect, it } from 'vitest';
import {
  MIN_STICKY_TABLE_HEIGHT,
  stickyTableHeight,
  updateStickyHeaderOffset,
  updateStickyTableHeight
} from './stickyHeader';

function fakeWindow({ innerHeight = 900, scrollY = 0, scrollHeight = 900 } = {}) {
  return {
    innerHeight,
    scrollY,
    document: { documentElement: { scrollHeight } }
  };
}

function fakeContainer({ top = 200, headers = [] } = {}) {
  return {
    style: {
      maxHeight: '',
      properties: {},
      setProperty(name, value) {
        this.properties[name] = value;
      }
    },
    getBoundingClientRect: () => ({ top, height: 0 }),
    querySelectorAll: () => headers
  };
}

describe('stickyTableHeight', () => {
  it('takes the height left in the viewport', () => {
    expect(stickyTableHeight({ viewportHeight: 900, containerTop: 200 })).toBe(700);
  });

  it('leaves the room of the content under the table', () => {
    expect(stickyTableHeight({ viewportHeight: 900, containerTop: 200, pageOverflow: 65 })).toBe(
      635
    );
  });

  it('ignores a page shorter than the viewport', () => {
    expect(stickyTableHeight({ viewportHeight: 900, containerTop: 200, pageOverflow: -300 })).toBe(
      700
    );
  });

  it('keeps a minimum height when the table starts low on the page', () => {
    expect(stickyTableHeight({ viewportHeight: 500, containerTop: 700 })).toBe(
      MIN_STICKY_TABLE_HEIGHT
    );
  });
});

describe('updateStickyTableHeight', () => {
  it('fills the viewport below the table', () => {
    const container = fakeContainer({ top: 200 });

    expect(updateStickyTableHeight(container, fakeWindow())).toBe(700);
    expect(container.style.maxHeight).toBe('700px');
  });

  it('takes the page padding under the table into account', () => {
    const container = fakeContainer({ top: 200 });

    expect(updateStickyTableHeight(container, fakeWindow({ scrollHeight: 965 }))).toBe(635);
    expect(container.style.maxHeight).toBe('635px');
  });

  it('measures the table from the top of the page, not of the screen', () => {
    const container = fakeContainer({ top: 50 });

    expect(updateStickyTableHeight(container, fakeWindow({ scrollY: 150 }))).toBe(700);
  });

  it('does nothing without a container', () => {
    expect(updateStickyTableHeight(null, fakeWindow())).toBeNull();
  });
});

describe('updateStickyHeaderOffset', () => {
  it('pins the second header under the first one', () => {
    const container = fakeContainer({
      headers: [
        { getBoundingClientRect: () => ({ height: 41.5 }) },
        { getBoundingClientRect: () => ({ height: 40 }) }
      ]
    });

    updateStickyHeaderOffset(container);

    expect(container.style.properties['--khq-first-header-height']).toBe('42px');
  });

  it('leaves a single header alone', () => {
    const container = fakeContainer({
      headers: [{ getBoundingClientRect: () => ({ height: 40 }) }]
    });

    updateStickyHeaderOffset(container);

    expect(container.style.properties['--khq-first-header-height']).toBeUndefined();
  });
});
