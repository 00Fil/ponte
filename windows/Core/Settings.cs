using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using System.Text.Json.Serialization;

namespace Ponte;

public sealed class Settings
{
    public static readonly string Dir = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "Ponte");
    private static readonly string FilePath = Path.Combine(Dir, "settings.json");

    public string DeviceId { get; set; } = Guid.NewGuid().ToString();
    public string Name { get; set; } = Environment.MachineName;
    public string HubUrl { get; set; } = "";
    public string TokenProtected { get; set; } = "";
    public bool LanEnabled { get; set; } = true;
    public bool Screenshots { get; set; } = true;
    public string ScreenshotFolder { get; set; } = "";
    public bool ShowPhoneNotifications { get; set; } = true;
    public HashSet<string> Headphones { get; set; } = new();
    public int IdleMinutes { get; set; } = 10;
    /// <summary>Cuffie in cui far andare l'audio di questo PC ("" = passaggio automatico spento).</summary>
    public string PreferredHp { get; set; } = "";
    /// <summary>Se le cuffie preferite non ci sono: true = muto, false = casse.</summary>
    public bool FallbackMute { get; set; }
    /// <summary>Quando la musica parte qui gli altri dispositivi vanno in pausa (e viceversa).</summary>
    public bool AutoPause { get => false; set { } }
    /// <summary>Importi nascosti nelle dashboard (sfocati).</summary>
    public bool HideMoney { get; set; }
    /// <summary>Cartelle create in Condividi e dove sta ogni file (id → cartella). Solo su questo PC.</summary>
    public List<string> Folders { get; set; } = new();
    public Dictionary<string, string> FileFolders { get; set; } = new();
    /// <summary>Indirizzo segreto iCal del tuo Google Calendar (sola lettura).</summary>
    public string IcsUrl { get; set; } = "";
    /// <summary>Cartelle del backup su questo PC (null finché non si apre la prima volta), con le date dell'ultima copia e verifica.</summary>
    public List<BackupFolder>? BackupFolders { get; set; }
    public long LastBackup { get; set; }
    public long LastVerifiedOk { get; set; }
    /// <summary>Foto del fisico: fotocamera scelta, guida (0 sagoma, 1 griglia, 2 niente) e secondi del timer.</summary>
    public string BodyCamId { get; set; } = "";
    public int BodyGuide { get; set; }
    public int BodyTimer { get; set; } = 5;
    /// <summary>Telecamere nascoste su questo PC.</summary>
    public List<int> CamHidden { get; set; } = new();
    /// <summary>Configurazione iniziale completata.</summary>
    public bool Onboarded { get; set; }
    /// <summary>Ultimi indirizzi diretti noti di ogni dispositivo: servono quando il server non è raggiungibile.</summary>
    public Dictionary<string, List<string>> Peers { get; set; } = new();

    /// <summary>Il token sta su disco cifrato con DPAPI: si decifra solo con questo account Windows.</summary>
    [JsonIgnore]
    public string Token
    {
        get
        {
            if (TokenProtected.Length == 0) return "";
            try { return Encoding.UTF8.GetString(ProtectedData.Unprotect(Convert.FromBase64String(TokenProtected), null, DataProtectionScope.CurrentUser)); }
            catch (CryptographicException) { return ""; }
        }
        set => TokenProtected = value.Length == 0 ? "" : Convert.ToBase64String(ProtectedData.Protect(Encoding.UTF8.GetBytes(value), null, DataProtectionScope.CurrentUser));
    }

    [JsonIgnore]
    public string EffectiveScreenshotFolder =>
        ScreenshotFolder.Length > 0 ? ScreenshotFolder : Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.MyPictures), "Screenshots");

    public static Settings Load()
    {
        try
        {
            if (File.Exists(FilePath)) return JsonSerializer.Deserialize<Settings>(File.ReadAllText(FilePath)) ?? new Settings();
        }
        catch (Exception) { /* file rovinato: si riparte da zero */ }
        var s = new Settings();
        s.Save();
        return s;
    }

    public void Save()
    {
        Directory.CreateDirectory(Dir);
        File.WriteAllText(FilePath, JsonSerializer.Serialize(this, new JsonSerializerOptions { WriteIndented = true }));
    }

    /// <summary>"wss://host/ws" a partire da quello che scrive l'utente (host, https://host, wss://host/ws...).</summary>
    public string? WsUrl()
    {
        var u = HubUrl.Trim().TrimEnd('/');
        if (u.Length == 0) return null;
        if (u.StartsWith("https://")) u = "wss://" + u[8..];
        else if (u.StartsWith("http://")) u = "ws://" + u[7..];
        else if (!u.StartsWith("wss://") && !u.StartsWith("ws://")) u = "wss://" + u;
        return u.EndsWith("/ws") ? u : u + "/ws";
    }

    public string? HttpBase()
    {
        var w = WsUrl();
        if (w == null) return null;
        w = w[..^3];
        return w.StartsWith("wss://") ? "https://" + w[6..] : "http://" + w[5..];
    }
}
