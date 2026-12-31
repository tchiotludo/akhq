// Keeps the header of a list visible while its rows scroll.
//
// A `position: sticky` header only sticks inside its nearest scroll box, and the
// `.table-responsive` wrapper already is one because of `overflow-x: auto`. So
// the wrapper gets the height that is left in the viewport, which turns it into
// the vertical scroll box of the table: the rows scroll, the header stays on top
// and the horizontal scrolling of wide tables keeps working.

export const MIN_STICKY_TABLE_HEIGHT = 240;

export function stickyTableHeight({
  viewportHeight,
  containerTop,
  pageOverflow = 0,
  minHeight = MIN_STICKY_TABLE_HEIGHT
}) {
  const available = viewportHeight - containerTop - Math.max(pageOverflow, 0);
  return Math.max(Math.round(available), minHeight);
}

export function updateStickyTableHeight(container, win = window) {
  if (!container) {
    return null;
  }

  container.style.maxHeight = '';
  const containerTop = container.getBoundingClientRect().top + win.scrollY;
  let height = stickyTableHeight({ viewportHeight: win.innerHeight, containerTop });
  container.style.maxHeight = `${height}px`;

  // The table now reaches the bottom of the viewport, but the page can still be
  // taller than it: the padding under the table, or content after it. Take that
  // overflow away so the page keeps a single scroll box, the table one.
  const pageOverflow = win.document.documentElement.scrollHeight - win.innerHeight;
  const fitted = stickyTableHeight({
    viewportHeight: win.innerHeight,
    containerTop,
    pageOverflow
  });
  if (fitted !== height) {
    container.style.maxHeight = `${fitted}px`;
    height = fitted;
  }

  return height;
}

// A table with grouped columns has two header rows. The second one is pinned
// under the first, so it needs to know how tall the first one is.
export function updateStickyHeaderOffset(container) {
  if (!container) {
    return;
  }

  const headers = container.querySelectorAll('thead');
  if (headers.length < 2) {
    return;
  }

  const firstHeaderHeight = Math.round(headers[0].getBoundingClientRect().height);
  container.style.setProperty('--khq-first-header-height', `${firstHeaderHeight}px`);
}
