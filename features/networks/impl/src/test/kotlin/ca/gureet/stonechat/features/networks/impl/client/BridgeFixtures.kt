/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.client

/** Recorded-shape answers of a bridgev2 bridge, with placeholder values only. */
internal object BridgeFixtures {
    const val WHOAMI_V4 = """
    {
      "network": {
        "displayname": "WhatsApp",
        "network_url": "https://whatsapp.example.org",
        "network_icon": "mxc://example.org/whatsapp",
        "network_id": "whatsapp",
        "beeper_bridge_type": "whatsapp"
      },
      "login_flows": [
        {"id": "qr", "name": {"key": "mautrix-whatsapp:login.flow.qr.name", "text": "QR code"},
         "description": {"text": "Scan a QR code", "params": {"n": 2, "who": {"text": "you"}, "gone": null}}},
        {"id": "passkey", "name": {"text": "Passkey"}, "description": {"text": "Use a passkey"},
         "required_client_capabilities": ["webauthn"]},
        {"id": "cookies", "name": {"text": "Browser"}, "description": {"text": "Log in in a browser"},
         "required_client_capabilities": ["webview_third_party_cookies"]}
      ],
      "homeserver": "example.org",
      "bridge_bot": "@whatsappbot:example.org",
      "command_prefix": "!wa",
      "management_room": "!management:example.org",
      "some_future_key": {"ignored": true},
      "logins": [
        {
          "id": "login-1",
          "name": "Test Login",
          "profile": {"phone": "+10000000000", "name": "Test User", "avatar": "mxc://example.org/avatar"},
          "state": {"state_event": "CONNECTED", "timestamp": 1723294560531, "message": "Connected"},
          "space_room": "!space:example.org"
        },
        {
          "id": "login-2",
          "name": "Second",
          "profile": {},
          "state": {"state_event": "SOMETHING_NEW", "timestamp": 1723294560531}
        }
      ]
    }
    """

    const val WHOAMI_V3 = """
    {
      "network": {"displayname": "Signal", "network_url": "https://signal.example.org", "network_icon": "mxc://example.org/signal",
                  "network_id": "signal", "beeper_bridge_type": "signal"},
      "login_flows": [{"id": "qr", "name": "QR code", "description": "Scan a QR code"}],
      "homeserver": "example.org",
      "bridge_bot": "@signalbot:example.org",
      "command_prefix": "!signal",
      "logins": []
    }
    """

    const val FLOWS_V4 = """{"flows": [{"id": "password", "name": {"text": "Password"}, "description": {"text": "Log in with a password"}}]}"""
    const val FLOWS_V3 = """{"flows": [{"id": "password", "name": "Password", "description": "Log in with a password"}]}"""

    const val STEP_USER_INPUT_V4 = """
    {"login_id": "process-1", "type": "user_input", "step_id": "fi.mau.dummy.password", "txn_id": "txn-1",
     "instructions": {"text": "Enter your details"},
     "user_input": {"can_cancel": true, "fields": [
        {"type": "username", "id": "username", "name": {"text": "Username"}, "placeholder": {"text": "name"}},
        {"type": "password", "id": "password", "name": {"text": "Password"}, "min_length": 4, "max_length": 64},
        {"type": "select", "id": "method", "name": {"text": "Method"}, "options": [{"value": "sms", "label": {"text": "Text message"}}]},
        {"type": "telepathy", "id": "future", "name": {"text": "Future"}, "optional": true}
     ]}}
    """

    const val STEP_USER_INPUT_V3 = """
    {"login_id": "process-1", "type": "user_input", "step_id": "fi.mau.dummy.password", "txn_id": "txn-1",
     "instructions": "Enter your details",
     "user_input": {"fields": [
        {"type": "username", "id": "username", "name": "Username", "description": "Your name", "pattern": "^[a-z]+$"},
        {"type": "select", "id": "method", "name": "Method", "options": ["sms", "call"]},
        {"type": "2fa_code", "id": "code", "name": "Code", "default_value": "000"}
     ]}}
    """

    const val STEP_DISPLAY_QR = """
    {"login_id": "process-1", "type": "display_and_wait", "step_id": "fi.mau.dummy.qr", "txn_id": "txn-2",
     "instructions": {"text": "Scan the code"},
     "display_and_wait": {"type": "qr", "data": "qr-data", "can_cancel": true}}
    """

    const val STEP_DISPLAY_UNKNOWN = """
    {"login_id": "process-1", "type": "display_and_wait", "step_id": "fi.mau.dummy.hologram", "txn_id": "txn-3",
     "instructions": "Look at the hologram", "display_and_wait": {"type": "hologram"}}
    """

    const val STEP_COOKIES = """
    {"login_id": "process-1", "type": "cookies", "step_id": "fi.mau.dummy.cookies", "txn_id": "txn-4",
     "instructions": {"text": "Log in in the browser"},
     "cookies": {"url": "https://login.example.org", "user_agent_hints": ["desktop"], "wait_for_url_pattern": "^https://example.org/done",
                 "extract_js": "1", "init_js": "2", "hidden": true,
                 "fields": [{"type": "cookie", "name": "session", "cookie_domain": "example.org"},
                            {"type": "request_header", "name": "X-Token", "request_url_regex": "api"},
                            {"type": "carrier_pigeon", "name": "future"}]}}
    """

    const val STEP_COMPLETE = """
    {"login_id": "process-1", "type": "complete", "step_id": "fi.mau.dummy.complete", "instructions": "Logged in",
     "complete": {"user_login_id": "login-1"}}
    """

    const val STEP_CLIENT_HTTP = """
    {"login_id": "process-1", "type": "client_http", "step_id": "fi.mau.dummy.http",
     "client_http": {"request_id": "r", "method": "GET", "url": "https://example.org"}}
    """

    const val STEP_WEBAUTHN = """{"login_id": "process-1", "type": "webauthn", "step_id": "fi.mau.dummy.webauthn", "webauthn": {"publicKey": {}}}"""
    const val STEP_UNKNOWN = """{"login_id": "process-1", "type": "teleport", "step_id": "fi.mau.dummy.teleport"}"""

    fun error(errcode: String, message: String = "message") = """{"errcode": "$errcode", "error": "$message"}"""
}
