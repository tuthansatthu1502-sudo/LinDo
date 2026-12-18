// Disposable profiles and a private, loopback-only TLS origin. No real user, site or proxy settings.
using System.Diagnostics;
using System.Net;
using System.Net.Security;
using System.Net.Sockets;
using System.Security.Cryptography;
using System.Security.Cryptography.X509Certificates;
using System.Text;
using Microsoft.Web.WebView2.Core;
using Microsoft.Web.WebView2.WinForms;

static class Lab {
    const int Proxy = 10808;
    static volatile bool abort;
    static int count429;
    static string pin = "";
    static readonly string root = Directory.CreateTempSubdirectory("lindo-lab-").FullName;

    [STAThread]
    static int Main(string[] args) {
        int exit = 1;
        using var window = new Form();
        window.Shown += async (_, _) => {
            try {
                if (args.Length >= 1 && args[0] == "memory-budget") {
                    exit = await RunMemoryBudget(window);
                } else {
                    exit = await Run(window, int.Parse(args[0]), args[1]);
                }
            }
            catch (Exception ex) { Console.Error.WriteLine(ex); }
            finally { window.Close(); }
        };
        Application.Run(window);
        return exit;
    }

    static async Task<int> Run(Form window, int gateway, string mode) {
        using var rsa = RSA.Create(2048);
        pin = Convert.ToBase64String(SHA256.HashData(rsa.ExportSubjectPublicKeyInfo()));
        var req = new CertificateRequest("CN=forum.test", rsa, HashAlgorithmName.SHA256, RSASignaturePadding.Pkcs1);
        var san = new SubjectAlternativeNameBuilder();
        san.AddDnsName("forum.test");
        req.CertificateExtensions.Add(san.Build());
        // SChannel needs a key container. Re-import the test-only key, without
        // installing the certificate in a trust store, and delete it on dispose.
        using var ephemeral = req.CreateSelfSigned(DateTimeOffset.UtcNow.AddHours(-1), DateTimeOffset.UtcNow.AddDays(1));
        using var cert = new X509Certificate2(ephemeral.Export(X509ContentType.Pfx));
        using var origin = new TcpListener(IPAddress.Loopback, 0);
        origin.Start();
        int port = ((IPEndPoint)origin.LocalEndpoint).Port;
        _ = Serve(origin, cert, false);
        var config = new {
            log = new { loglevel = "info" },
            inbounds = new[] { new { listen = "127.0.0.1", port = Proxy, protocol = "mixed", settings = new { auth = "noauth" } } },
            outbounds = new[] { new { protocol = "freedom", settings = new { redirect = $"127.0.0.1:{port}" } } }
        };
        var file = Path.Combine(root, "fixture.json");
        File.WriteAllText(file, System.Text.Json.JsonSerializer.Serialize(config));
        using var core = Process.Start("core/xray.exe", $"run -c \"{file}\"")!;
        try {
            for (int n=0; ; n++) {
                if (core.HasExited || n > 80) throw new Exception("Xray did not start");
                using var check = new TcpClient();
                try { await check.ConnectAsync(IPAddress.Loopback, Proxy); break; }
                catch (SocketException) { await Task.Delay(100); }
            }
            Console.WriteLine($"mode={mode} engine={CoreWebView2Environment.GetAvailableBrowserVersionString()}");
            Require(await Navigate(window, Proxy, "native-ok") == 200);
            Require(await Navigate(window, gateway, "gateway-ok") == 200);
            abort = true;
            var nativeError = await Navigate(window, Proxy, "native-cut");
            var gatewayError = await Navigate(window, gateway, "gateway-cut");
            Require(nativeError <= 0 && gatewayError <= 0);
            abort = false;
            Require(await Navigate(window, gateway, "gateway-recovered") == 200);
            Require(await Navigate(window, Proxy, "native-after-tls") <= 0);
            Require(await Navigate(window, gateway, "gateway-after-tls") <= 0);
            Require(await Navigate(window, gateway, "gateway-session") == 200);
            Require(count429 == 1);
        } finally {
            if (!core.HasExited) core.Kill(true);
            await core.WaitForExitAsync();
        }
        // Separate fault injection, not an assumption about Xray: a local HTTP proxy
        // can defer its CONNECT response until the upstream TCP connection succeeds.
        using var slow = new TcpListener(IPAddress.Loopback, Proxy);
        slow.Start();
        _ = Serve(slow, cert, true);
        Require(await Navigate(window, Proxy, "native-slow") == 200);
        Require(await Navigate(window, gateway, "gateway-slow") == 200);
        return 0;
    }

    static void Require(bool ok) {
        if (!ok) throw new Exception("WebView2 control and gateway must agree");
    }

    static async Task<int> Navigate(Form window, int port, string name) {
        using var view = new WebView2 { Dock = DockStyle.Fill };
        window.Controls.Add(view);
        var options = new CoreWebView2EnvironmentOptions {
            AdditionalBrowserArguments = $"--proxy-server=http://127.0.0.1:{port} --proxy-bypass-list=<-loopback> --ignore-certificate-errors-spki-list={pin} --disable-background-networking --disable-features=msWebOOUI,msPdfOOUI,msSmartScreenProtection"
        };
        var env = await CoreWebView2Environment.CreateAsync(null, Path.Combine(root, name), options);
        await view.EnsureCoreWebView2Async(env);
        if (name == "gateway-session") {
            // Keep the same profile and WebView2 instance across a local synthetic
            // login, a server limit and a user-initiated follow-up.
            Require(await Load(view, "fixture-login", "login") == 200);
            Require(await Load(view, "limited", "limited") == 429);
            await Task.Delay(1050);
            return await Load(view, "session-intact", "session");
        }
        return await Load(view, name, name.EndsWith("-after-tls") ? "abort" : "about");
    }

    static async Task<int> Load(WebView2 view, string name, string path) {
        var done = new TaskCompletionSource<int>(TaskCreationOptions.RunContinuationsAsynchronously);
        var watch = Stopwatch.StartNew();
        void Completed(object sender, CoreWebView2NavigationCompletedEventArgs e) {
            Console.WriteLine($"{name} success={e.IsSuccess} HTTP={e.HttpStatusCode} error={e.WebErrorStatus} ({(int)e.WebErrorStatus}) ms={watch.ElapsedMilliseconds}");
            if (e.IsSuccess && e.HttpStatusCode == 0) return;
            done.TrySetResult(e.HttpStatusCode > 0 ? e.HttpStatusCode : -(int)e.WebErrorStatus);
        }
        view.CoreWebView2.NavigationCompleted += Completed;
        try {
            view.CoreWebView2.Navigate("https://forum.test/" + path);
            return await done.Task.WaitAsync(TimeSpan.FromSeconds(20));
        } finally { view.CoreWebView2.NavigationCompleted -= Completed; }
    }

    static async Task Serve(TcpListener listener, X509Certificate2 cert, bool slow) {
        while (true) {
            var client = await listener.AcceptTcpClientAsync();
            _ = Respond(client, cert, slow);
        }
    }

    static async Task Respond(TcpClient client, X509Certificate2 cert, bool slow) {
        using (client) try {
            Console.WriteLine($"origin accepted slow={slow} abort={abort}");
            var stream = client.GetStream();
            if (slow) {
                using var connect = new StreamReader(stream, Encoding.ASCII, false, 1024, true);
                if (await connect.ReadLineAsync() != "CONNECT forum.test:443 HTTP/1.1") return;
                while (!string.IsNullOrEmpty(await connect.ReadLineAsync())) {}
                await Task.Delay(7000);
                await stream.WriteAsync("HTTP/1.1 200 Connection established\r\n\r\n"u8.ToArray());
            }
            if (abort) {
                var data = new byte[16384];
                if (await stream.ReadAsync(data) > 0) await Task.Delay(1000);
                return;
            }
            using var tls = new SslStream(stream);
            await tls.AuthenticateAsServerAsync(cert);
            using var request = new StreamReader(tls, Encoding.ASCII, false, 1024, true);
            var line = await request.ReadLineAsync();
            Console.WriteLine($"origin path={line?.Split(' ').ElementAtOrDefault(1)?.Split('?')[0]}");
            bool signedIn = false;
            string header;
            while (!string.IsNullOrEmpty(header = await request.ReadLineAsync())) {
                if (header.StartsWith("Cookie:", StringComparison.OrdinalIgnoreCase)
                    && header.Contains("lab_session=present")) signedIn = true;
            }
            if (line?.StartsWith("GET /abort ") == true) {
                await tls.ShutdownAsync();
                return;
            }
            var status = "200 OK";
            var body = "ok";
            var contentType = "text/html";
            if (line?.StartsWith("GET /login ") == true) {
                status += "\r\nSet-Cookie: lab_session=present; Secure; HttpOnly; Path=/";
            } else if (line?.StartsWith("GET /limited ") == true) {
                Interlocked.Increment(ref count429);
                status = "429 Too Many Requests\r\nRetry-After: 1";
            } else if (line?.StartsWith("GET /session ") == true && !signedIn) {
                status = "401 Unauthorized";
            } else if (line?.StartsWith("GET /assets/spa-bundle.js ") == true) {
                contentType = "application/javascript";
                body = "window.__heavySpa = new Array(250000).fill('discourse_ember_bundle_payload');";
            } else if (line?.StartsWith("GET /topic/") == true) {
                body = "<!doctype html><html><head><meta name=\"csrf-token\" content=\"tok\"><script src=\"/assets/spa-bundle.js\"></script></head><body><div id=\"data-preloaded\" data-preloaded=\"{}\">topic</div></body></html>";
            }
            var bodyBytes = Encoding.ASCII.GetBytes(body);
            await tls.WriteAsync(Encoding.ASCII.GetBytes($"HTTP/1.1 {status}\r\nContent-Type: {contentType}\r\nConnection: close\r\nContent-Length: {bodyBytes.Length}\r\n\r\n"));
            await tls.WriteAsync(bodyBytes);
        } catch (Exception e) { Console.WriteLine($"origin: {e.GetType().Name} {e.GetBaseException().Message}"); }
    }

    static double MeasureEnvPrivateMb(CoreWebView2Environment env) {
        long sum = 0;
        var seen = new HashSet<uint>();
        foreach (var info in env.GetProcessInfos()) {
            if (info.ProcessId <= 0 || !seen.Add((uint)info.ProcessId)) continue;
            try {
                using var proc = Process.GetProcessById(info.ProcessId);
                sum += proc.PrivateMemorySize64;
            } catch { }
        }
        return sum / (1024.0 * 1024.0);
    }

    // T5-A (LD-098) Windows WebView2 memory budget & idle-eviction cookie survival lab:
    // 1. Cold lazy guest idle (`main` WebView2 only, `forum` uncreated): total WebView2 private <= 450 MB.
    // 2. Hidden `forum` bridge with static `/assets/*` blocked + 10 topic loads + idle eviction to `about:blank`
    //    + `MemoryUsageTargetLevel.Low`: total WebView2 private <= 550 MB AND `lab_session` cookie stays HTTP 200.
    static async Task<int> RunMemoryBudget(Form window) {
        using var rsa = RSA.Create(2048);
        pin = Convert.ToBase64String(SHA256.HashData(rsa.ExportSubjectPublicKeyInfo()));
        var req = new CertificateRequest("CN=forum.test", rsa, HashAlgorithmName.SHA256, RSASignaturePadding.Pkcs1);
        var san = new SubjectAlternativeNameBuilder();
        san.AddDnsName("forum.test");
        req.CertificateExtensions.Add(san.Build());
        using var ephemeral = req.CreateSelfSigned(DateTimeOffset.UtcNow.AddHours(-1), DateTimeOffset.UtcNow.AddDays(1));
        using var cert = new X509Certificate2(ephemeral.Export(X509ContentType.Pfx));
        using var origin = new TcpListener(IPAddress.Loopback, 0);
        origin.Start();
        int port = ((IPEndPoint)origin.LocalEndpoint).Port;
        _ = Serve(origin, cert, false);

        using var mainView = new WebView2 { Dock = DockStyle.Fill };
        window.Controls.Add(mainView);
        var mainEnv = await CoreWebView2Environment.CreateAsync(null, Path.Combine(root, "mem-main"));
        await mainView.EnsureCoreWebView2Async(mainEnv);
        mainView.CoreWebView2.NavigateToString("<!doctype html><html><body><h1>Lindo Welcome</h1></body></html>");
        await Task.Delay(600);
        var coldGuestMb = MeasureEnvPrivateMb(mainEnv);
        Console.WriteLine($"T5A coldGuestMainMb={coldGuestMb:F1}");
        Require(coldGuestMb <= 450.0);

        using var bridgeHost = new Form { ShowInTaskbar = false, Opacity = 0, Width = 480, Height = 380 };
        using var bridgeView = new WebView2 { Dock = DockStyle.Fill };
        bridgeHost.Controls.Add(bridgeView);
        bridgeHost.Show();
        bridgeHost.Hide();
        var bridgeOpts = new CoreWebView2EnvironmentOptions {
            AdditionalBrowserArguments = $"--host-resolver-rules=\"MAP forum.test 127.0.0.1:{port}\" --ignore-certificate-errors-spki-list={pin} --disable-background-networking --disable-features=msWebOOUI,msPdfOOUI,msSmartScreenProtection"
        };
        var bridgeEnv = await CoreWebView2Environment.CreateAsync(null, Path.Combine(root, "mem-forum"), bridgeOpts);
        await bridgeView.EnsureCoreWebView2Async(bridgeEnv);
        bridgeView.CoreWebView2.AddWebResourceRequestedFilter("https://forum.test/*", CoreWebView2WebResourceContext.Script);
        bridgeView.CoreWebView2.WebResourceRequested += (_, e) => {
            if (e.Request.Uri.Contains("/assets/")) {
                e.Response = bridgeEnv.CreateWebResourceResponse(Stream.Null, 204, "No Content", "Cache-Control: no-store");
            }
        };

        Require(await Load(bridgeView, "mem-login", "login") == 200);
        for (int i = 1; i <= 10; i++) {
            Require(await Load(bridgeView, $"mem-topic-{i}", $"topic/{i}") == 200);
        }
        var activeTotalMb = MeasureEnvPrivateMb(mainEnv) + MeasureEnvPrivateMb(bridgeEnv);
        bridgeView.CoreWebView2.Navigate("about:blank");
        bridgeView.CoreWebView2.MemoryUsageTargetLevel = CoreWebView2MemoryUsageTargetLevel.Low;
        await Task.Delay(1200);
        var evictedTotalMb = MeasureEnvPrivateMb(mainEnv) + MeasureEnvPrivateMb(bridgeEnv);
        Console.WriteLine($"T5A activeTotalMb={activeTotalMb:F1} evictedTotalMb={evictedTotalMb:F1}");
        Require(evictedTotalMb <= 550.0);
        Require(await Load(bridgeView, "mem-wake-session", "session") == 200);
        return 0;
    }
}
