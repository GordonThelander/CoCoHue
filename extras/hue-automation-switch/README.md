# Hue Automation Switch

A Hubitat switch that turns one automation on the Hue bridge on or off, for example **Mimic presence**.
On enables the automation on the bridge, Off disables it. For automations the Hue app starts with a play button,
such as Mimic presence, On also starts it and Off stops it, and the switch shows on only while it is running. The switch reads the
automation back from the bridge after each change and on Refresh, so it always shows what the bridge has.

This is an add-on kept beside CoCoHue, not part of it. It uses the bridge key CoCoHue already holds.

## Install

1. Drivers Code → New Driver → Import, and paste:
   `https://raw.githubusercontent.com/GordonThelander/CoCoHue/master/extras/hue-automation-switch/hue-automation-switch.groovy`
2. Devices → Add Device → Virtual, and pick **Hue Automation Switch** as the type.
3. In the device's preferences set:
   - **Hue automation name**: the name exactly as the Hue app shows it, e.g. `Mimic presence`.
   - **Hue bridge IP address**.
   - **CoCoHue Bridge app id**: open the CoCoHue Bridge app; the number in the page address
     (`/installedapp/configure/<id>`) is the id.
4. Save Preferences. The switch shows the automation's current state.

Make one device per automation you want to control.

## Notes

- The bridge key is read once from the CoCoHue Bridge app through the hub's own local page, then kept in
  the device. That needs the hub's local pages reachable without Hub Login Security.
- Nothing runs on a timer. Each command is one call to the bridge to find the automation and one to change it.
  If the automation is switched in the Hue app, press Refresh (or refresh it from a rule) to update the switch.
- Uses the bridge's v2 API (`behavior_instance`), so it needs a v2 bridge.
