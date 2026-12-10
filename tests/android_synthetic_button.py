"""Android CI-only overlay of Integration 2.0.0 synthetic button fixture; no real actions."""
from homeassistant.components.button import ButtonEntity
from homeassistant.helpers.device_registry import DeviceInfo
from .synthetic_press_log import NAME, append_press


async def async_setup_entry(hass, entry, async_add_entities):
    async_add_entities([SyntheticButton(source, suffix)
        for source in ("synthetic-a", "synthetic-b")
        for suffix in ("guard_on", "guard_off", "autolaunch_on", "autolaunch_off")])


class SyntheticButton(ButtonEntity):
    _attr_has_entity_name = True
    _attr_should_poll = False

    def __init__(self, source, suffix):
        self._attr_unique_id = f"prizrak_{source}_{suffix}"
        self._attr_device_info = DeviceInfo(identifiers={("prizrak", source)}, name=source)
        self._attr_name = suffix
        self._attr_available = True
        self._source, self._suffix = source, suffix

    async def async_press(self):
        key = self._source + ":" + self._suffix
        # Persist evidence before acknowledging a synthetic press. A HA process
        # restart must not erase the command audit.
        await self.hass.async_add_executor_job(append_press, self.hass.config.path(NAME), key)
        counts = self.hass.data.setdefault("rak_ha_foundation_lab.presses", {})
        counts[key] = counts.get(key, 0) + 1
