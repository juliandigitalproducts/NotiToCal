# KI-Zugriff über MCP (ab 0.1.11)

NotiToCal bietet KI-Assistenten eine Schnittstelle nach dem Model Context Protocol (MCP). Sie ist **standardmäßig aus**
und läuft nur, wenn sie unter *Einstellungen › KI-Zugriff (MCP)* eingeschaltet ist **und** das Gerät in einem WLAN ist,
das der Nutzer dort freigegeben hat (ab Werk keins; Kabelnetz nur, wenn eigens freigegeben). Von außerhalb des Heimnetzes
ist sie nicht erreichbar.

## Verbindung

| | |
|---|---|
| Transport | MCP „Streamable HTTP“, nur POST, Antworten als `application/json` (kein SSE-Stream) |
| Adresse | `http://<WLAN-IP des Geräts>:8765/mcp` (ist der Port belegt, nimmt die App einen freien; die App zeigt die echte Adresse) |
| Autodiscovery | DNS-SD/mDNS (Android NSD), Diensttyp `_mcp._tcp`, Name `NotiToCal`, TXT: `path=/mcp`, `auth=bearer`, `proto=2025-06-18`, `app=notitocal`, `version` |
| Anmeldung | `Authorization: Bearer ntc_…` (Token aus der App, wird nur beim Erstellen angezeigt, in der App nur als SHA-256 gespeichert) |
| Protokollversionen | `2025-06-18`, `2025-03-26`, `2024-11-05` |

Dienst im Heimnetz finden (macOS):

~~~sh
dns-sd -B _mcp._tcp            # NotiToCal erscheint
dns-sd -L NotiToCal _mcp._tcp  # Host, Port und TXT-Einträge
~~~

Beispiel für einen MCP-Client mit HTTP-Transport (Adresse und Token sind Platzhalter):

~~~json
{
  "mcpServers": {
    "notitocal": {
      "type": "http",
      "url": "http://192.168.1.20:8765/mcp",
      "headers": { "Authorization": "Bearer ntc_…" }
    }
  }
}
~~~

## Zugriffsarten (pro Token)

| Zugriff | Werkzeuge | Daten |
|---|---|---|
| Anonymisiert (`ANONYMIZED`) | get_status, list_activity, get_activity_entry, analyze_text, create_entry (nur als Vorschlag) | immer anonymisiert, Rückübersetzung in der App |
| Einstellungen (`CONFIG`) | get_status, get_settings, update_settings | keine Nachrichten, kein Verlauf |
| Nur lesen (`READ_ONLY`) | get_status, list_activity, get_activity_entry | anonymisiert; Schalter pro Token für Klartext |
| Vollzugriff (`FULL`) | alle, zusätzlich create_entry mit `deliver`, confirm_entry, dismiss_entry | Klartext |

**Anonymisierung:** Eigene Aliasse (Einstellungen › Datenschutz), Links, E-Mail-Adressen, Telefonnummern (ab 8 Ziffern)
und alle Absender- und Gruppennamen aus dem Verlauf verlassen die App als Platzhalter wie `«Person 1»` oder `«Link 2»`.
Schickt die KI Platzhalter zurück (z. B. in create_entry), übersetzt die App sie vor der Verarbeitung zurück. Die Tabelle
liegt nur im Speicher der App, pro Token; nach einem Neustart oder Widerruf beginnt sie neu. Namen, die nie geschrieben
haben, kennt die App nicht; sie bleiben im Text stehen.

## Sicherheit

- Aus, bis der Nutzer einschaltet; der Server bindet nur an die WLAN-/LAN-Adresse, nie an mobile Daten.
- **Nur in freigegebenen WLANs** (`McpConfig.trustedNetworks`, nach WLAN-Name; `trustEthernet` fürs Kabelnetz): Server
  und mDNS-Ankündigung laufen nur dort, also nicht im Hotel-, Café- oder Büro-WLAN. Android nennt den WLAN-Namen nur mit
  Standortzugriff; ohne ihn bleibt der Server aus, die App bietet die Berechtigung an. Ein WLAN-Name lässt sich fälschen,
  das Token schützt weiterhin jeden Aufruf; die Verbindung ist unverschlüsseltes HTTP.
- Jede Anfrage: Absender muss aus dem Heimnetz kommen (private IPv4, IPv6 ULA/Link-Local; CGNAT 100.64/10 zählt nicht),
  keine Browser-Anfragen (jeder Origin-Header, auch `null` → 403, Schutz vor DNS-Rebinding), gültiges Token, nach
  10 falschen Tokens 10 Minuten Sperre pro Adresse, Body höchstens 512 KB. Eine Anfrage muss innerhalb von 20 Sekunden
  vollständig ankommen (die Antwort ebenso abgeholt werden), sonst wird die Verbindung getrennt; so belegen langsame
  Verbindungen die 8 Plätze nicht.
- API-Schlüssel und Passwörter liegen im SecretStore und sind nie Teil einer Antwort.
- **Keine Änderung mit Folgen ohne Freigabe:** Direkt ändern darf die KI nur die harmlosen Einstellungen in
  `McpTools.DIRECT_KEYS` (Zeiten, Schwellen, Anzeige, Stichwortlisten). Alles andere (Ziele, Server, KI-Anbieter und
  -Anweisungen, Bilderkennung per KI, Quellen wie Screenshots oder Zwischenablage, Standort, automatisches Eintragen,
  Duplikat-Automatik, Webhooks u. a.) landet als Freigabe in der App (mit Benachrichtigung) und gilt erst nach
  „Erlauben“; das gilt auch für jede künftig neue Einstellung. `McpTest.jedeEinstellungIstEingeordnet` verlangt für jedes
  Feld von `AppSettings` eine Einordnung. Werte werden vorher geprüft; ungültige Werte werden abgelehnt.
- `get_settings` lässt Heimort und -koordinaten, IMAP-Konten und Telefonnummer weg (`McpTools.HIDDEN_KEYS`).
- Die MCP-Konfiguration selbst (an/aus, Tokens) ist über MCP nicht änderbar und nicht Teil der Sicherung.

## Öffentliche Route (vorbereitet, nicht aktiv)

`McpTransport` trennt Protokoll und Transport. `PublicRouteTransport` und `McpConfig.publicRoute` sind angelegt,
aber `PublicRouteTransport.AVAILABLE = false`: der Schalter in der App ist gesperrt, `start()` verweigert. Eine spätere
Umsetzung (Relay oder Reverse-Proxy) muss TLS nutzen, den Token-Check im `McpGateway` behalten und
`viaPublicRoute = true` setzen.

## Code

`app/src/main/java/de/juliandigitalproducts/notitocal/mcp/`: McpConfig (Tokens, Store), McpAnonymizer, McpTools,
McpProtocol (JSON-RPC), McpTransport (Gateway, LAN-HTTP, öffentliche Route), McpNetworks (freigegebene WLANs),
McpController (Lebenszyklus, Autodiscovery).
Oberfläche: `ui/McpScreen.kt`. Tests: `McpTest` (echter MCP-Ablauf über HTTP auf 127.0.0.1).
