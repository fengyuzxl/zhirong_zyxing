function locate(element, { value, oldValue }) {
  if (value === oldValue) return;
  element.classList.toggle("record-located", Boolean(value));
  if (!value) {
    element.removeAttribute("tabindex");
    return;
  }
  element.tabIndex = -1;
  requestAnimationFrame(() => {
    if (!element.isConnected || !element.classList.contains("record-located")) return;
    element.scrollIntoView({ block: "center", inline: "nearest" });
    element.focus({ preventScroll: true });
  });
}

export const vLocateRecord = { mounted: locate, updated: locate };
