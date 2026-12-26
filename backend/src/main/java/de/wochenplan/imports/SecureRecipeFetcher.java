package de.wochenplan.imports;

import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import java.io.ByteArrayOutputStream;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.IDN;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.Semaphore;
import java.util.regex.Pattern;

/**
 * Minimal HTTP/1.1 client with explicit DNS pinning. Every socket is connected
 * to an IP address that was checked immediately before connection; redirects
 * are revalidated and never delegated to a system proxy.
 */
final class SecureRecipeFetcher {
    static final int MAX_RESPONSE_BYTES = 2 * 1024 * 1024;
    static final int MAX_REDIRECTS = 5;
    static final Duration TOTAL_TIMEOUT = Duration.ofSeconds(15);
    static final String USER_AGENT = "WochenplanRecipeImporter/1.0";
    private static final String USER_AGENT_PRODUCT = "WochenplanRecipeImporter";
    private static final int MAX_HEADER_BYTES = 32 * 1024;
    private static final int CONNECT_TIMEOUT_MS = 3_000;
    private static final int READ_TIMEOUT_MS = 4_000;
    private static final int MAX_ROBOTS_BYTES = 256 * 1024;
    private static final Pattern STRICT_IPV4 = Pattern.compile("\\d{1,3}(?:\\.\\d{1,3}){3}");
    private static final ThreadPoolExecutor DNS_EXECUTOR = new ThreadPoolExecutor(
            4, 4, 0, TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(16), runnable -> {
        Thread thread = new Thread(runnable, "recipe-import-dns");
        thread.setDaemon(true);
        return thread;
    }, new ThreadPoolExecutor.AbortPolicy());
    private static final Semaphore ACTIVE_IMPORTS = new Semaphore(4);

    FetchResult fetchPage(URI start) {
        long deadline = System.nanoTime() + TOTAL_TIMEOUT.toNanos();
        boolean acquired = false;
        try {
            long remaining = deadline - System.nanoTime();
            acquired = remaining > 0 && ACTIVE_IMPORTS.tryAcquire(remaining, TimeUnit.NANOSECONDS);
            if (!acquired) throw networkFailure("Der Importdienst ist ausgelastet oder das Zeitlimit ist abgelaufen.");
            return fetchRedirectChain(start, deadline, true);
        } catch (ImportException e) {
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw networkFailure("Der Abruf wurde unterbrochen.");
        } catch (RuntimeException e) {
            throw new ImportException("NETWORK", "Die Rezeptseite konnte nicht sicher abgerufen werden.");
        } finally {
            if (acquired) ACTIVE_IMPORTS.release();
        }
    }

    private FetchResult fetchRedirectChain(URI start, long deadline, boolean checkRobots) {
        URI current = start;
        Set<String> visited = new HashSet<>();
        Map<String, RobotsPolicy> robotsCache = new HashMap<>();
        for (int redirects = 0; ; redirects++) {
            checkDeadline(deadline);
            current = validateUri(current.toString());
            if (!visited.add(current.toString())) {
                throw networkFailure("Die Zielseite enthält eine Weiterleitungsschleife.");
            }
            if (checkRobots) {
                URI pageUri = current;
                RobotsPolicy policy = robotsCache.computeIfAbsent(originKey(pageUri),
                        ignored -> loadRobots(pageUri, deadline));
                if (!policy.allows(current.getRawPath() + query(current))) {
                    throw new ImportException("ROBOTS", "Die Robots-Regeln dieser Website erlauben den Abruf nicht.");
                }
            }
            HttpResponse response = request(current, deadline, MAX_RESPONSE_BYTES);
            if (!isRedirect(response.status())) {
                if (response.status() < 200 || response.status() >= 300) {
                    throw networkFailure("Die Zielseite antwortete mit einem nicht erfolgreichen Status.");
                }
                String type = response.firstHeader("content-type");
                if (type == null) {
                    throw new ImportException("PARSER", "Die Zielseite gibt keinen unterstützten Inhaltstyp an.");
                }
                return new FetchResult(current, type, response.body());
            }
            if (redirects >= MAX_REDIRECTS) {
                throw networkFailure("Die Zielseite überschreitet das Weiterleitungslimit.");
            }
            String location = response.firstHeader("location");
            if (location == null || location.isBlank()) {
                throw networkFailure("Die Zielseite enthält eine ungültige Weiterleitung.");
            }
            try {
                current = current.resolve(new URI(location.trim()));
            } catch (IllegalArgumentException | URISyntaxException e) {
                throw networkFailure("Die Zielseite enthält eine ungültige Weiterleitung.");
            }
        }
    }

    private RobotsPolicy loadRobots(URI page, long deadline) {
        URI robotsUri;
        try {
            robotsUri = new URI(page.getScheme() + "://" + page.getRawAuthority() + "/robots.txt");
        } catch (URISyntaxException e) {
            throw urlFailure("Die Adresse der Robots-Datei ist ungültig.");
        }
        FetchResult result;
        try {
            result = fetchRobotsRedirectChain(robotsUri, deadline);
        } catch (ImportException e) {
            if (e.code().equals("ROBOTS") || e.code().equals("URL") || e.code().equals("NETWORK")) throw e;
            throw new ImportException("ROBOTS",
                    "Die Robots-Regeln konnten nicht zuverlässig abgerufen oder ausgewertet werden.");
        }
        // fetchRobotsRedirectChain encodes non-success statuses as special synthetic results.
        if (result.status() == 404 || result.status() == 410) {
            return RobotsPolicy.allowAll();
        }
        if (result.status() == 401 || result.status() == 403) {
            throw new ImportException("ROBOTS", "Die Robots-Regeln verweigern den automatisierten Abruf.");
        }
        if (result.status() != 200 || result.contentType() == null
                || !result.contentType().toLowerCase(Locale.ROOT).startsWith("text/plain")) {
            throw new ImportException("ROBOTS",
                    "Die Robots-Regeln konnten nicht zuverlässig abgerufen oder ausgewertet werden.");
        }
        if (result.body().length > MAX_ROBOTS_BYTES) {
            throw new ImportException("ROBOTS", "Die Robots-Datei überschreitet das erlaubte Größenlimit.");
        }
        try {
            String robotsText = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(result.body())).toString();
            if (!robotsText.isEmpty() && robotsText.charAt(0) == '\uFEFF') {
                robotsText = robotsText.substring(1);
            }
            return RobotsPolicy.parse(robotsText);
        } catch (CharacterCodingException e) {
            throw new ImportException("ROBOTS", "Die Robots-Datei ist nicht zuverlässig auswertbar.");
        }
    }

    private FetchResult fetchRobotsRedirectChain(URI start, long deadline) {
        URI current = start;
        Set<String> visited = new HashSet<>();
        for (int redirects = 0; ; redirects++) {
            checkDeadline(deadline);
            current = validateUri(current.toString());
            if (!visited.add(current.toString())) {
                throw networkFailure("Die Robots-Adresse enthält eine Weiterleitungsschleife.");
            }
            HttpResponse response = request(current, deadline, MAX_ROBOTS_BYTES);
            if (!isRedirect(response.status())) {
                return new FetchResult(current, response.firstHeader("content-type"),
                        response.body(), response.status());
            }
            if (redirects >= MAX_REDIRECTS) {
                throw networkFailure("Die Robots-Adresse überschreitet das Weiterleitungslimit.");
            }
            String location = response.firstHeader("location");
            if (location == null) throw networkFailure("Die Robots-Weiterleitung ist ungültig.");
            try {
                URI next = validateUri(current.resolve(new URI(location.trim())).toString());
                if (!sameOrigin(current, next)) {
                    throw new ImportException("ROBOTS",
                            "Die Robots-Datei leitet auf eine andere Website um; deren Regeln können nicht sicher geprüft werden.");
                }
                current = next;
            } catch (IllegalArgumentException | URISyntaxException e) {
                throw networkFailure("Die Robots-Weiterleitung ist ungültig.");
            }
        }
    }

    private HttpResponse request(URI uri, long deadline, int bodyLimit) {
        List<InetAddress> addresses = resolveAndValidate(uri.getHost(), deadline);
        IOException lastFailure = null;
        for (InetAddress address : addresses) {
            checkDeadline(deadline);
            try {
                return requestPinned(uri, address, deadline, bodyLimit);
            } catch (IOException e) {
                lastFailure = e;
            }
        }
        throw networkFailure(lastFailure == null
                ? "Die Zieladresse konnte nicht erreicht werden."
                : "Die Zieladresse konnte nicht sicher abgerufen werden.");
    }

    private HttpResponse requestPinned(URI uri, InetAddress address, long deadline, int bodyLimit)
            throws IOException {
        int port = effectivePort(uri);
        Socket plain = new Socket();
        int timeout = remainingMillis(deadline, CONNECT_TIMEOUT_MS);
        plain.connect(new InetSocketAddress(address, port), timeout);
        plain.setSoTimeout(remainingMillis(deadline, READ_TIMEOUT_MS));
        Socket socket = plain;
        try {
            if ("https".equals(uri.getScheme())) {
                String tlsHost = stripBrackets(uri.getHost());
                SSLSocket tls = (SSLSocket) ((SSLSocketFactory) SSLSocketFactory.getDefault())
                        .createSocket(plain, tlsHost, port, true);
                SSLParameters parameters = tls.getSSLParameters();
                parameters.setEndpointIdentificationAlgorithm("HTTPS");
                if (!(address instanceof Inet4Address) && !(address instanceof Inet6Address)) {
                    throw new IOException("Unexpected address family.");
                }
                if (!isIpLiteral(tlsHost)) {
                    parameters.setServerNames(List.of(new javax.net.ssl.SNIHostName(tlsHost)));
                }
                tls.setSSLParameters(parameters);
                tls.setSoTimeout(remainingMillis(deadline, READ_TIMEOUT_MS));
                tls.startHandshake();
                socket = tls;
            }
            OutputStream output = socket.getOutputStream();
            String path = uri.getRawPath();
            if (path == null || path.isEmpty()) path = "/";
            String requestTarget = path + query(uri);
            String hostHeader = hostHeader(uri);
            String request = "GET " + requestTarget + " HTTP/1.1\r\n"
                    + "Host: " + hostHeader + "\r\n"
                    + "User-Agent: " + USER_AGENT + "\r\n"
                    + "Accept: text/html, application/xhtml+xml, application/ld+json\r\n"
                    + "Accept-Encoding: identity\r\n"
                    + "Connection: close\r\n\r\n";
            output.write(request.getBytes(StandardCharsets.US_ASCII));
            output.flush();
            BufferedInputStream input = new BufferedInputStream(socket.getInputStream());
            HttpResponse response = readResponse(input, bodyLimit, deadline, socket);
            return response;
        } finally {
            try {
                socket.close();
            } finally {
                if (socket != plain) plain.close();
            }
        }
    }

    private HttpResponse readResponse(InputStream input, int bodyLimit, long deadline, Socket socket) throws IOException {
        String statusLine = readLine(input, 8192, deadline, socket);
        if (statusLine == null || !statusLine.matches("HTTP/1\\.[01] [0-9]{3}(?: .*)?")) {
            throw new IOException("Invalid HTTP status line.");
        }
        int status = Integer.parseInt(statusLine.substring(9, 12));
        Map<String, List<String>> headers = new HashMap<>();
        int total = statusLine.length();
        while (true) {
            String line = readLine(input, MAX_HEADER_BYTES, deadline, socket);
            if (line == null) throw new IOException("Truncated HTTP headers.");
            total += line.length() + 2;
            if (total > MAX_HEADER_BYTES) throw new IOException("HTTP headers too large.");
            if (line.isEmpty()) break;
            if (line.charAt(0) == ' ' || line.charAt(0) == '\t') throw new IOException("Folded headers rejected.");
            int colon = line.indexOf(':');
            if (colon < 1) throw new IOException("Malformed HTTP header.");
            String name = line.substring(0, colon).trim().toLowerCase(Locale.ROOT);
            if (!name.matches("[a-z0-9!#$%&'*+.^_`|~-]+")) throw new IOException("Malformed HTTP header name.");
            headers.computeIfAbsent(name, ignored -> new ArrayList<>()).add(line.substring(colon + 1).trim());
        }
        String transfer = first(headers, "transfer-encoding");
        String contentLength = first(headers, "content-length");
        if (headers.getOrDefault("content-length", List.of()).size() > 1
                || headers.getOrDefault("transfer-encoding", List.of()).size() > 1) {
            throw new IOException("Duplicate HTTP body framing headers.");
        }
        if (transfer != null && contentLength != null) throw new IOException("Ambiguous HTTP body framing.");
        byte[] body;
        if (transfer != null) {
            if (!transfer.equalsIgnoreCase("chunked")) throw new IOException("Unsupported transfer encoding.");
            body = readChunked(input, bodyLimit, deadline, socket);
        } else if (contentLength != null) {
            long length;
            try {
                if (!contentLength.matches("[0-9]{1,12}")) throw new NumberFormatException();
                length = Long.parseLong(contentLength);
            } catch (NumberFormatException e) {
                throw new IOException("Invalid content length.");
            }
            if (length > bodyLimit) throw new IOException("HTTP body too large.");
            body = readFixed(input, (int) length, deadline, socket);
        } else {
            body = readUntilEof(input, bodyLimit, deadline, socket);
        }
        return new HttpResponse(status, headers, body);
    }

    private byte[] readFixed(InputStream input, int count, long deadline, Socket socket) throws IOException {
        byte[] result = new byte[count];
        int offset = 0;
        while (offset < count) {
            checkDeadlineIo(deadline);
            socket.setSoTimeout(remainingMillis(deadline, READ_TIMEOUT_MS));
            int read = input.read(result, offset, count - offset);
            if (read < 0) throw new IOException("Truncated HTTP body.");
            offset += read;
        }
        return result;
    }

    private byte[] readUntilEof(InputStream input, int limit, long deadline, Socket socket) throws IOException {
        ByteArrayOutputStream result = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int read;
        socket.setSoTimeout(remainingMillis(deadline, READ_TIMEOUT_MS));
        while ((read = input.read(buffer)) != -1) {
            checkDeadlineIo(deadline);
            if (result.size() + read > limit) throw new IOException("HTTP body too large.");
            result.write(buffer, 0, read);
            socket.setSoTimeout(remainingMillis(deadline, READ_TIMEOUT_MS));
        }
        return result.toByteArray();
    }

    private byte[] readChunked(InputStream input, int limit, long deadline, Socket socket) throws IOException {
        ByteArrayOutputStream result = new ByteArrayOutputStream();
        while (true) {
            String line = readLine(input, 1024, deadline, socket);
            if (line == null) throw new IOException("Truncated chunked body.");
            int extension = line.indexOf(';');
            String sizeText = extension < 0 ? line : line.substring(0, extension);
            if (!sizeText.matches("[0-9A-Fa-f]{1,8}")) throw new IOException("Invalid chunk size.");
            long size = Long.parseLong(sizeText, 16);
            if (size == 0) {
                int trailerBytes = 0;
                while (true) {
                    String trailer = readLine(input, MAX_HEADER_BYTES, deadline, socket);
                    if (trailer == null) throw new IOException("Truncated chunk trailer.");
                    trailerBytes += trailer.length() + 2;
                    if (trailerBytes > MAX_HEADER_BYTES) throw new IOException("Chunk trailers too large.");
                    if (trailer.isEmpty()) break;
                }
                return result.toByteArray();
            }
            if (size > limit || result.size() + size > limit) throw new IOException("HTTP body too large.");
            byte[] chunk = readFixed(input, (int) size, deadline, socket);
            result.write(chunk);
            socket.setSoTimeout(remainingMillis(deadline, READ_TIMEOUT_MS));
            if (input.read() != '\r' || input.read() != '\n') throw new IOException("Invalid chunk terminator.");
        }
    }

    private String readLine(InputStream input, int maxLength, long deadline, Socket socket) throws IOException {
        ByteArrayOutputStream line = new ByteArrayOutputStream();
        boolean cr = false;
        while (line.size() <= maxLength) {
            checkDeadlineIo(deadline);
            socket.setSoTimeout(remainingMillis(deadline, READ_TIMEOUT_MS));
            int value = input.read();
            if (value < 0) return null;
            if (cr) {
                if (value != '\n') throw new IOException("Malformed HTTP line ending.");
                return line.toString(StandardCharsets.ISO_8859_1);
            }
            if (value == '\r') cr = true;
            else if (value == '\n' || value == 0) throw new IOException("Malformed HTTP line.");
            else line.write(value);
        }
        throw new IOException("HTTP line too long.");
    }

    private List<InetAddress> resolveAndValidate(String host, long deadline) {
        String normalized = stripBrackets(host);
        if (isIpLiteral(normalized)) {
            InetAddress literal = parseLiteral(normalized);
            if (!isPublicAddress(literal)) {
                throw urlFailure("Die Zieladresse ist keine zulässige öffentliche IP-Adresse.");
            }
            return List.of(literal);
        }
        if (!validHostname(normalized)) throw urlFailure("Der Hostname der URL ist ungültig.");
        Future<InetAddress[]> future;
        try {
            future = DNS_EXECUTOR.submit(() -> InetAddress.getAllByName(normalized));
        } catch (RuntimeException e) {
            throw networkFailure("Die Namensauflösung ist momentan ausgelastet.");
        }
        try {
            long remaining = deadline - System.nanoTime();
            if (remaining <= 0) throw new TimeoutException();
            InetAddress[] answers = future.get(remaining, TimeUnit.NANOSECONDS);
            if (answers.length == 0) throw networkFailure("Der Hostname hat keine DNS-Adresse geliefert.");
            List<InetAddress> validated = new ArrayList<>();
            for (InetAddress answer : answers) {
                if (!isPublicAddress(answer)) {
                    throw urlFailure("Mindestens eine DNS-Antwort ist keine zulässige öffentliche IP-Adresse.");
                }
                validated.add(answer);
            }
            return List.copyOf(validated);
        } catch (TimeoutException e) {
            future.cancel(true);
            throw networkFailure("Die Namensauflösung hat das Zeitlimit überschritten.");
        } catch (InterruptedException e) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            throw networkFailure("Die Namensauflösung wurde unterbrochen.");
        } catch (java.util.concurrent.ExecutionException e) {
            throw networkFailure("Der Hostname konnte nicht aufgelöst werden.");
        }
    }

    static URI validateUri(String input) {
        if (input == null || input.isBlank() || input.length() > 2048) {
            throw urlFailure("Gib eine gültige öffentliche HTTP(S)-URL ein.");
        }
        try {
            URI uri = new URI(input.trim());
            String scheme = uri.getScheme();
            if (scheme == null || (!scheme.equalsIgnoreCase("http") && !scheme.equalsIgnoreCase("https"))
                    || !uri.isAbsolute() || uri.isOpaque() || uri.getRawUserInfo() != null
                    || uri.getHost() == null || uri.getRawAuthority() == null) {
                throw urlFailure("Nur absolute HTTP(S)-URLs ohne Zugangsdaten sind zulässig.");
            }
            int port = uri.getPort();
            int expected = scheme.equalsIgnoreCase("https") ? 443 : 80;
            if (port != -1 && port != expected) throw urlFailure("Nur die öffentlichen HTTP-/HTTPS-Ports sind zulässig.");
            String host = stripBrackets(uri.getHost());
            if (host.indexOf('%') >= 0 || !isIpLiteral(host) && !validHostname(host)) {
                throw urlFailure("Der Hostname der URL ist ungültig.");
            }
            if (uri.getRawPath() != null && containsControl(uri.getRawPath())
                    || uri.getRawQuery() != null && containsControl(uri.getRawQuery())) {
                throw urlFailure("Die URL enthält unzulässige Zeichen.");
            }
            String rawPath = uri.getRawPath() == null || uri.getRawPath().isEmpty() ? "/" : uri.getRawPath();
            if (hasAmbiguousPath(rawPath)) {
                throw urlFailure("Der URL-Pfad enthält nicht eindeutig auswertbare Kodierungen.");
            }
            String normalizedScheme = scheme.toLowerCase(Locale.ROOT);
            String authority = uri.getRawAuthority().toLowerCase(Locale.ROOT);
            return new URI(normalizedScheme + "://" + authority + rawPath
                    + (uri.getRawQuery() == null ? "" : "?" + uri.getRawQuery()));
        } catch (URISyntaxException | IllegalArgumentException e) {
            throw urlFailure("Gib eine gültige öffentliche HTTP(S)-URL ein.");
        }
    }

    static boolean isPublicAddress(InetAddress address) {
        byte[] bytes = address.getAddress();
        if (address instanceof Inet4Address || bytes.length == 4) {
            return isPublicIpv4(bytes);
        }
        if (!(address instanceof Inet6Address) || bytes.length != 16 || address.isAnyLocalAddress()
                || address.isLoopbackAddress() || address.isLinkLocalAddress() || address.isSiteLocalAddress()
                || address.isMulticastAddress()) {
            return false;
        }
        // Permit only global-unicast 2000::/3, and conservatively reject special,
        // transition, documentation and translation ranges.
        if ((bytes[0] & 0xE0) != 0x20) return false;
        return !(prefix(bytes, new byte[]{0x20, 0x01, 0x00, 0x00}, 23)
                || prefix(bytes, new byte[]{0x20, 0x01, 0x0d, (byte) 0xb8}, 32)
                || prefix(bytes, new byte[]{0x20, 0x02}, 16)
                || prefix(bytes, new byte[]{0x20, 0x01, 0x00, 0x20}, 28)
                || prefix(bytes, new byte[]{0x3f, (byte) 0xff}, 20));
    }

    private static boolean isPublicIpv4(byte[] bytes) {
        if (bytes.length != 4) return false;
        int a = bytes[0] & 255, b = bytes[1] & 255, c = bytes[2] & 255;
        return !(a == 0 || a == 10 || a == 127 || a >= 224
                || a == 100 && b >= 64 && b <= 127
                || a == 169 && b == 254
                || a == 172 && b >= 16 && b <= 31
                || a == 192 && b == 0 && c == 0
                || a == 192 && b == 0 && c == 2
                || a == 192 && b == 88 && c == 99
                || a == 192 && b == 168
                || a == 198 && (b == 18 || b == 19)
                || a == 198 && b == 51 && c == 100
                || a == 203 && b == 0 && c == 113);
    }

    private static boolean prefix(byte[] address, byte[] network, int bits) {
        for (int i = 0; i < bits / 8; i++) if (address[i] != network[i]) return false;
        int remaining = bits % 8;
        return remaining == 0 || ((address[bits / 8] ^ network[bits / 8]) & (0xff << (8 - remaining))) == 0;
    }

    private static InetAddress parseLiteral(String host) {
        try {
            if (STRICT_IPV4.matcher(host).matches()) {
                String[] parts = host.split("\\.");
                byte[] bytes = new byte[4];
                for (int i = 0; i < 4; i++) {
                    int part = Integer.parseInt(parts[i]);
                    if (part > 255) throw new NumberFormatException();
                    bytes[i] = (byte) part;
                }
                return InetAddress.getByAddress(bytes);
            }
            return InetAddress.getByName(host);
        } catch (UnknownHostException | NumberFormatException e) {
            throw urlFailure("Die IP-Adresse in der URL ist ungültig.");
        }
    }

    private static boolean validHostname(String host) {
        if (host == null || host.length() > 253 || host.isBlank() || host.endsWith(".")) return false;
        try {
            String ascii = IDN.toASCII(host, IDN.USE_STD3_ASCII_RULES);
            if (ascii.length() > 253) return false;
            for (String label : ascii.split("\\.", -1)) {
                if (label.isEmpty() || label.length() > 63 || label.startsWith("-") || label.endsWith("-")) return false;
                for (int i = 0; i < label.length(); i++) {
                    char c = label.charAt(i);
                    if (!(c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || c == '-')) {
                        return false;
                    }
                }
            }
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static boolean isIpLiteral(String host) {
        return host != null && (host.indexOf(':') >= 0 || STRICT_IPV4.matcher(host).matches());
    }

    private static String stripBrackets(String host) {
        return host != null && host.startsWith("[") && host.endsWith("]")
                ? host.substring(1, host.length() - 1) : host;
    }

    private static int effectivePort(URI uri) {
        return uri.getPort() == -1 ? ("https".equals(uri.getScheme()) ? 443 : 80) : uri.getPort();
    }

    private static String hostHeader(URI uri) {
        String host = uri.getHost();
        if (host.indexOf(':') >= 0 && !host.startsWith("[")) host = "[" + host + "]";
        return host;
    }

    private static String query(URI uri) {
        return uri.getRawQuery() == null ? "" : "?" + uri.getRawQuery();
    }

    private static String originKey(URI uri) {
        return uri.getScheme() + "://" + uri.getRawAuthority().toLowerCase(Locale.ROOT);
    }

    private static boolean sameOrigin(URI left, URI right) {
        return left.getScheme().equalsIgnoreCase(right.getScheme())
                && stripBrackets(left.getHost()).equalsIgnoreCase(stripBrackets(right.getHost()))
                && effectivePort(left) == effectivePort(right);
    }

    private static boolean containsControl(String value) {
        for (int i = 0; i < value.length(); i++) if (Character.isISOControl(value.charAt(i))) return true;
        return false;
    }

    private static boolean hasAmbiguousPath(String path) {
        String lower = path.toLowerCase(Locale.ROOT);
        if (path.indexOf('\\') >= 0 || lower.contains("%2f") || lower.contains("%5c") || lower.contains("%25")) {
            return true;
        }
        String canonical = canonicalRobotsPath(path);
        for (String segment : canonical.split("/", -1)) {
            if (segment.equals(".") || segment.equals("..")) return true;
        }
        return false;
    }

    private static String canonicalRobotsPath(String value) {
        StringBuilder normalized = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char current = value.charAt(i);
            if (current == '%' && i + 2 < value.length()) {
                int high = Character.digit(value.charAt(i + 1), 16);
                int low = Character.digit(value.charAt(i + 2), 16);
                if (high >= 0 && low >= 0) {
                    char decoded = (char) ((high << 4) | low);
                    if (isUnreserved(decoded)) normalized.append(decoded);
                    else normalized.append('%').append(Character.toUpperCase(value.charAt(i + 1)))
                            .append(Character.toUpperCase(value.charAt(i + 2)));
                    i += 2;
                    continue;
                }
            }
            normalized.append(current);
        }
        return normalized.toString();
    }

    private static boolean isUnreserved(char value) {
        return value >= 'a' && value <= 'z' || value >= 'A' && value <= 'Z'
                || value >= '0' && value <= '9' || value == '-' || value == '.' || value == '_' || value == '~';
    }

    private static boolean isRedirect(int status) {
        return status == 301 || status == 302 || status == 303 || status == 307 || status == 308;
    }

    private static String first(Map<String, List<String>> headers, String name) {
        List<String> values = headers.get(name);
        return values == null || values.isEmpty() ? null : values.get(0);
    }

    private static void checkDeadline(long deadline) {
        if (System.nanoTime() >= deadline) throw networkFailure("Der Abruf hat das Zeitlimit überschritten.");
    }

    private static void checkDeadlineIo(long deadline) throws IOException {
        if (System.nanoTime() >= deadline) throw new IOException("Request deadline exceeded.");
    }

    private static int remainingMillis(long deadline, int cap) {
        long nanos = deadline - System.nanoTime();
        if (nanos <= 0) throw networkFailure("Der Abruf hat das Zeitlimit überschritten.");
        return (int) Math.max(1, Math.min(cap, TimeUnit.NANOSECONDS.toMillis(nanos)));
    }

    private static ImportException urlFailure(String message) {
        return new ImportException("URL", message);
    }

    private static ImportException networkFailure(String message) {
        return new ImportException("NETWORK", message);
    }

    record FetchResult(URI finalUri, String contentType, byte[] body, int status) {
        FetchResult(URI finalUri, String contentType, byte[] body) {
            this(finalUri, contentType, body, 200);
        }
    }

    private record HttpResponse(int status, Map<String, List<String>> headers, byte[] body) {
        String firstHeader(String name) {
            return first(headers, name);
        }
    }

    /**
     * Small fail-closed robots.txt evaluator. Groups are selected by the
     * most-specific matching user-agent; longest matching rule wins and Allow
     * wins ties. Malformed rules fail closed rather than becoming permission.
     */
    static final class RobotsPolicy {
        private final List<Rule> rules;
        private RobotsPolicy(List<Rule> rules) { this.rules = rules; }

        static RobotsPolicy allowAll() { return new RobotsPolicy(List.of()); }

        static RobotsPolicy parse(String text) {
            List<AgentGroup> groups = new ArrayList<>();
            List<String> agents = new ArrayList<>();
            List<Rule> rules = new ArrayList<>();
            boolean sawRule = false;
            for (String sourceLine : text.split("\\r?\\n")) {
                String line = sourceLine.split("#", 2)[0].trim();
                if (line.isEmpty()) continue;
                int colon = line.indexOf(':');
                if (colon <= 0) throw new ImportException("ROBOTS", "Die Robots-Datei ist nicht zuverlässig auswertbar.");
                String field = line.substring(0, colon).trim().toLowerCase(Locale.ROOT);
                String value = line.substring(colon + 1).trim();
                if (field.equals("user-agent")) {
                    if (sawRule && !agents.isEmpty()) {
                        groups.add(new AgentGroup(List.copyOf(agents), List.copyOf(rules)));
                        agents.clear();
                        rules.clear();
                        sawRule = false;
                    }
                    if (value.isEmpty() || value.length() > 200
                            || !value.equals("*") && !value.matches("[A-Za-z0-9_-]+")) {
                        throw new ImportException("ROBOTS", "Die Robots-Datei enthält eine ungültige Agent-Regel.");
                    }
                    agents.add(value.toLowerCase(Locale.ROOT));
                } else if ((field.equals("allow") || field.equals("disallow")) && !agents.isEmpty()) {
                    sawRule = true;
                    if (value.length() > 2048) {
                        throw new ImportException("ROBOTS", "Die Robots-Datei enthält eine zu lange Regel.");
                    }
                    if (!value.isEmpty()) {
                        if (!value.startsWith("/") && !value.startsWith("*")) {
                            throw new ImportException("ROBOTS", "Die Robots-Datei enthält eine ungültige Pfadregel.");
                        }
                        rules.add(new Rule(field.equals("allow"), value));
                    }
                } else if (field.equals("allow") || field.equals("disallow")) {
                    throw new ImportException("ROBOTS", "Die Robots-Datei enthält eine Regel ohne Agent.");
                } else if (field.equals("sitemap")) {
                    // Sitemap metadata is not a crawl rule and does not affect this page.
                } else if (field.equals("user-agent") || field.isEmpty()) {
                    throw new ImportException("ROBOTS", "Die Robots-Datei ist nicht zuverlässig auswertbar.");
                }
            }
            if (!agents.isEmpty()) groups.add(new AgentGroup(List.copyOf(agents), List.copyOf(rules)));
            int best = -1;
            List<Rule> selected = new ArrayList<>();
            for (AgentGroup group : groups) {
                int specificity = group.agents().stream()
                        .filter(agent -> !agent.equals("*")
                                && USER_AGENT_PRODUCT.toLowerCase(Locale.ROOT).startsWith(agent))
                        .mapToInt(String::length).max().orElse(group.agents().contains("*") ? 0 : -1);
                if (specificity > best) {
                    best = specificity;
                    selected.clear();
                    selected.addAll(group.rules());
                } else if (specificity == best && specificity >= 0) {
                    selected.addAll(group.rules());
                }
            }
            return new RobotsPolicy(List.copyOf(selected));
        }

        boolean allows(String pathAndQuery) {
            String canonicalPathAndQuery = canonicalRobotsPath(pathAndQuery);
            Rule winner = null;
            int best = -1;
            for (Rule rule : rules) {
                int specificity = rule.specificity();
                if (specificity > best && rule.matches(canonicalPathAndQuery)) {
                    winner = rule;
                    best = specificity;
                } else if (specificity == best && rule.matches(canonicalPathAndQuery) && rule.allow()) {
                    winner = rule;
                }
            }
            return winner == null || winner.allow();
        }

        private record AgentGroup(List<String> agents, List<Rule> rules) {}
        private record Rule(boolean allow, String pattern) {
            int specificity() {
                return (int) canonicalRobotsPath(pattern).chars().filter(c -> c != '*' && c != '$').count();
            }
            boolean matches(String path) {
                String normalizedPattern = canonicalRobotsPath(pattern);
                StringBuilder regex = new StringBuilder("^");
                for (int i = 0; i < normalizedPattern.length(); i++) {
                    char c = normalizedPattern.charAt(i);
                    if (c == '*') regex.append(".*");
                    else if (c == '$' && i == pattern.length() - 1) regex.append('$');
                    else regex.append(Pattern.quote(String.valueOf(c)));
                }
                return Pattern.compile(regex.toString()).matcher(path).find();
            }
        }
    }
}
