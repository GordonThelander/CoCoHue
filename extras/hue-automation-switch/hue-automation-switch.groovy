/**
 * Hue Automation Switch
 *
 * A switch that enables or disables one automation (behavior instance) on a Philips Hue bridge,
 * for example "Mimic presence". On = automation running (Mimic presence is enabled and started, as
 * the Hue app's play button does), Off = stopped or disabled. The switch reads the
 * automation back after every change, and on Refresh.
 *
 * The bridge key is read once from the CoCoHue bridge app on this hub (its local statusJson), and
 * kept in this device's state, so no key is typed into a setting. If the bridge refuses the key,
 * it is read again once. Reading it needs the hub's local pages open without Hub Login Security.
 *
 * Hub cost: nothing runs on a schedule. Each command is one HTTPS call to the bridge to find the
 * automation, plus one to change it. The CoCoHue read happens only when no key is cached.
 */
import groovy.json.JsonOutput
import groovy.json.JsonSlurper

metadata {
    definition(name: 'Hue Automation Switch', namespace: 'gordon', author: 'Gordon Thelander',
               importUrl: 'https://raw.githubusercontent.com/GordonThelander/CoCoHue/master/extras/hue-automation-switch/hue-automation-switch.groovy') {
        capability 'Actuator'
        capability 'Switch'
        capability 'Refresh'
        attribute 'automationStatus', 'string'
    }
    preferences {
        input 'automationName', 'text', title: 'Hue automation name', defaultValue: 'Mimic presence', required: true
        input 'bridgeIp', 'text', title: 'Hue bridge IP address', required: true
        input 'cocohueAppId', 'number', title: 'CoCoHue Bridge app id (the number in its app page address)', required: true
        input 'logInfo', 'bool', title: 'Log changes', defaultValue: true
    }
}

void installed() { refresh() }
void updated() { state.remove('key'); refresh() }

void on() { setEnabled(true) }
void off() { setEnabled(false) }

void refresh() {
    Map b = findAutomation()
    if (b) report(b)
}

/**
 * Mimic presence (a "PM" automation, with a pm_state) runs only when started, as the Hue app's play button does:
 * enabled alone leaves it "stopped". So for it On enables it and sends the start trigger, and Off sends stop; the
 * switch follows whether it is running. Other automations (Wake up and the like) run while enabled.
 */
private void setEnabled(boolean want) {
    Map b = findAutomation()
    if (!b) return
    String path = "/clip/v2/resource/behavior_instance/${b.id}"
    Map r
    if (isPm(b)) {
        if (want && !b.enabled && bridge('PUT', path, [enabled: true]) == null) return
        r = bridge('PUT', path, [trigger: [(want ? 'start' : 'stop'): [:]]])
    } else r = bridge('PUT', path, [enabled: want])
    if (r == null) return
    Map after = bridgeGetOne(b.id as String)
    report(after ?: b)
    runIn(5, 'refresh')
}

private boolean isPm(Map b) { b?.state instanceof Map && b.state.containsKey('pm_state') }

private void report(Map b) {
    boolean running = isPm(b) ? (b.enabled && b.state.pm_state != 'stopped') : (b.enabled as boolean)
    String sw = running ? 'on' : 'off'
    if (device.currentValue('switch') != sw && logInfo != false) log.info "${device.displayName}: ${automationName} is ${running ? (isPm(b) ? 'running' : 'enabled') : (isPm(b) ? 'stopped' : 'disabled')}"
    sendEvent(name: 'switch', value: sw)
    sendEvent(name: 'automationStatus', value: (b.state?.pm_state ?: b.status ?: 'unknown') as String)
}

private Map findAutomation() {
    Map r = bridge('GET', '/clip/v2/resource/behavior_instance', null)
    if (r == null) return null
    Map b = (r.data ?: []).find { (it.metadata?.name ?: '').trim().equalsIgnoreCase((automationName ?: '').trim()) } as Map
    if (!b) {
        log.warn "${device.displayName}: no Hue automation named '${automationName}'"
        sendEvent(name: 'automationStatus', value: 'not found')
    }
    return b
}

private Map bridgeGetOne(String id) {
    Map r = bridge('GET', "/clip/v2/resource/behavior_instance/${id}", null)
    return r?.data ? (r.data[0] as Map) : null
}

/** One call to the bridge. Re-reads the key from CoCoHue once if the bridge refuses it. */
private Map bridge(String method, String path, Map body, boolean retried = false) {
    String key = bridgeKey()
    if (!key) return null
    Map params = [uri: "https://${bridgeIp}", path: path, headers: ['hue-application-key': key],
                  ignoreSSLIssues: true, timeout: 10, contentType: 'application/json']
    if (body != null) { params.body = JsonOutput.toJson(body); params.requestContentType = 'application/json' }
    Map out = null
    try {
        Closure handle = { resp -> out = (resp.data instanceof Map) ? resp.data : new JsonSlurper().parseText(resp.data.text) as Map }
        if (method == 'PUT') httpPut(params, handle) else httpGet(params, handle)
    } catch (groovyx.net.http.HttpResponseException e) {
        if ((e.statusCode == 401 || e.statusCode == 403) && !retried) {
            state.remove('key')
            return bridge(method, path, body, true)
        }
        log.error "${device.displayName}: Hue bridge ${method} ${path} failed: ${e.statusCode}"
        sendEvent(name: 'automationStatus', value: "bridge error ${e.statusCode}")
        return null
    } catch (Exception e) {
        log.error "${device.displayName}: Hue bridge ${method} ${path} failed: ${e.message}"
        sendEvent(name: 'automationStatus', value: 'bridge unreachable')
        return null
    }
    if (out?.errors) log.warn "${device.displayName}: Hue bridge reported ${out.errors}"
    return out
}

/** The bridge key, from this device's state or, once, from the CoCoHue bridge app on this hub. */
private String bridgeKey() {
    if (state.key) return state.key as String
    try {
        httpGet([uri: 'http://127.0.0.1:8080', path: "/installedapp/statusJson/${cocohueAppId as Integer}", timeout: 15,
                 contentType: 'application/json']) { resp ->
            Map d = (resp.data instanceof Map) ? resp.data : new JsonSlurper().parseText(resp.data.text) as Map
            state.key = (d.appState ?: []).find { it.name == 'username' }?.value
        }
    } catch (Exception e) {
        log.error "${device.displayName}: could not read the bridge key from CoCoHue app ${cocohueAppId}: ${e.message}"
    }
    if (!state.key) sendEvent(name: 'automationStatus', value: 'no bridge key')
    return state.key as String
}
