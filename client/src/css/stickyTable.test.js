import { describe, expect, it } from 'vitest';
import { compile } from 'sass';
import { resolve } from 'node:path';

const compiledStyles = compile(resolve('src/index.scss'), {
  quietDeps: true,
  silenceDeprecations: ['color-functions', 'global-builtin', 'if-function', 'import', 'mixed-decls']
}).css;

describe('sticky table header styles', () => {
  it('keeps the header cells at the top of the scroll box', () => {
    expect(compiledStyles).toMatch(
      /\.khq-table-sticky > \.table > thead > tr > th\s*\{[^}]*position: sticky;[^}]*top: 0;/
    );
  });

  it('gives the header cells an opaque background over the rows', () => {
    expect(compiledStyles).toMatch(
      /\.khq-table-sticky > \.table > thead > tr > th\s*\{[^}]*background-color: var\(--bs-table-bg/
    );
  });

  it('pins the second header under the first one', () => {
    expect(compiledStyles).toMatch(
      /\.khq-table-sticky > \.table > thead \+ thead > tr > th\s*\{[^}]*top: var\(--khq-first-header-height, 0px\)/
    );
  });

  it('keeps the horizontal scrolling of wide tables', () => {
    expect(compiledStyles).toMatch(/\.khq-table-sticky\s*\{[^}]*overflow: auto;/);
  });
});
