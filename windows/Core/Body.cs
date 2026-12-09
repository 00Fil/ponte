using System.Globalization;
using System.Text;
using System.Text.Json.Nodes;

namespace Ponte;

/// <summary>Valori nutrizionali: kcal e grammi. Per 100 g negli alimenti, per la quantità nel diario.</summary>
public readonly record struct Nut(double Kcal, double P, double C, double Sugar, double F, double Fiber, double Salt)
{
    public static Nut operator +(Nut a, Nut b) => new(a.Kcal + b.Kcal, a.P + b.P, a.C + b.C, a.Sugar + b.Sugar, a.F + b.F, a.Fiber + b.Fiber, a.Salt + b.Salt);
    public static Nut operator *(Nut a, double k) => new(a.Kcal * k, a.P * k, a.C * k, a.Sugar * k, a.F * k, a.Fiber * k, a.Salt * k);
    public JsonArray ToJson() => new(Kcal, P, C, Sugar, F, Fiber, Salt);
    public static Nut Of(JsonNode? n)
    {
        if (n is not JsonArray a) return default;
        double V(int i) => i < a.Count && a[i] is JsonValue v && v.TryGetValue<double>(out var d) ? d : 0;
        return new Nut(V(0), V(1), V(2), V(3), V(4), V(5), V(6));
    }
}

public sealed record Food(string Id, string Name, string Brand, int Serving, Nut Per100);
/// <summary>Una voce del diario: Meal 0 colazione, 1 pranzo, 2 cena, 3 spuntino.</summary>
public sealed record Entry(string Id, string Day, int Meal, long Ts, string Name, double Grams, Nut N, string FoodId);
public sealed record PlanItem(string FoodId, string Name, double Grams, Nut N);
/// <summary>Un pasto del piano: Dow 0 lunedì … 6 domenica, Minute dalla mezzanotte.</summary>
/// <summary>Pasto del piano: [Text] righe com'è scritto, [Prep] preparazione, [Water] acqua col pasto; [Items] per calorie e diario.</summary>
public sealed record Slot(string Id, int Dow, int Minute, int Meal, string Label, List<PlanItem> Items, bool Train = false, List<string>? Text = null, List<string>? Prep = null, int Water = 0)
{
    public Nut Total => Items.Aggregate(default(Nut), (a, i) => a + i.N);
}
public sealed record Weigh(string Day, int Kg10) { public double Kg => Kg10 / 10.0; }
public sealed record Goals(int Kcal = 2200, int P = 140, int C = 250, int F = 70, int Fiber = 30, int GoalKg10 = 0, int Height = 0, int Sex = 0, int Age = 0, int Act = 1, int Water = 2000);

/// <summary>Palestra: schede, esercizi (serie, ripetizioni obiettivo, aumento e recupero) e serie fatte. Pesi in decimi di kg.</summary>
public sealed record Routine(string Id, string Name, int Order);
public sealed record Exercise(string Id, string Routine, string Name, int Sets, int Lo, int Hi, int Step10, int Rest, int Order);
public sealed record GymSet(string Id, string Day, string Ex, string Name, int Reps, int Kg10, long Ts)
{
    public double E1rm => Kg10 / 10.0 * (1 + Reps / 30.0);
}
/// <summary>Carico da battere oggi (doppia progressione): si sale quando tutte le serie arrivano al massimo delle ripetizioni.</summary>
public sealed record Target(int Kg10, int Reps, string? LastDay, List<GymSet> Last, bool Up)
{
    public static string Key(string name) => name.Trim().ToLowerInvariant();
    public static Target Of(Exercise e, List<GymSet> sets, string today)
    {
        var hist = sets.Where(s => Key(s.Name) == Key(e.Name) && string.CompareOrdinal(s.Day, today) < 0).GroupBy(s => s.Day).ToDictionary(g => g.Key, g => g.OrderBy(x => x.Ts).ToList());
        if (hist.Count == 0) return new Target(0, e.Lo, null, new(), false);
        var lastDay = hist.Keys.Max(StringComparer.Ordinal)!;
        var last = hist[lastDay];
        var top = last.Max(x => x.Kg10);
        var atTop = last.Where(x => x.Kg10 == top).ToList();
        var done = atTop.Count >= e.Sets && atTop.All(x => x.Reps >= e.Hi);
        return done ? new Target(top + e.Step10, e.Lo, lastDay, last, true) : new Target(top, Math.Clamp(atTop.Min(x => x.Reps) + 1, e.Lo, e.Hi), lastDay, last, false);
    }
}

public sealed class BodyState
{
    public List<Food> Foods { get; init; } = new();
    public List<Entry> Entries { get; init; } = new();
    public List<Slot> Slots { get; init; } = new();
    public List<Weigh> Weights { get; init; } = new();
    public Goals Goals { get; init; } = new();
    public List<Routine> Routines { get; init; } = new();
    public List<Exercise> Exercises { get; init; } = new();
    public List<GymSet> Sets { get; init; } = new();
    public Dictionary<string, int> Water { get; init; } = new();
    public int TrainMask { get; init; } = 0b0011111;

    /// <summary>Giorno di allenamento: previsto nella settimana oppure con serie registrate.</summary>
    public bool Training(string day)
    {
        var dow = ((int)BodyStore.KeyTime(day).DayOfWeek + 6) % 7;
        return ((TrainMask >> dow) & 1) == 1 || Sets.Any(s => s.Day == day);
    }
}

/// <summary>
/// Corpo, identico ad Android (it.ponte.Body): alimenti, diario, piano settimanale, pesate e obiettivi come registri "l'ultimo che scrive vince",
/// sincronizzati dal server (/api/body) e tra i dispositivi col messaggio "body". Le foto del fisico non passano di qui: restano sul dispositivo.
/// </summary>
public sealed class BodyStore
{
    public static readonly string[] Meals = { "Colazione", "Pranzo", "Cena", "Spuntino" };
    private static readonly string[] Groups = { "fd", "lg", "sl", "wt", "cfg", "rt", "ex", "ws", "wa" };

    private readonly Router _r;
    private readonly string _file = Path.Combine(Settings.Dir, "body.json");
    private readonly object _lock = new();
    private readonly Dictionary<string, Dictionary<string, JsonObject>> _doc = new();
    private HttpClient? _http;
    private CancellationTokenSource? _debounce;

    public BodyState State { get; private set; } = new();

    public BodyStore(Router r)
    {
        _r = r;
        foreach (var g in Groups) _doc[g] = new();
        try { if (File.Exists(_file) && JsonNode.Parse(File.ReadAllText(_file)) is JsonObject o) Merge(o); } catch (Exception) { }
        Publish();
    }

    public static string DayKey(DateTime? d = null) => (d ?? DateTime.Now).ToString("yyyyMMdd", CultureInfo.InvariantCulture);
    public static DateTime KeyTime(string k) => DateTime.TryParseExact(k, "yyyyMMdd", CultureInfo.InvariantCulture, DateTimeStyles.None, out var d) ? d : DateTime.MinValue;
    private static long Now => DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();

    private static long Num(JsonNode? n)
    {
        if (n is not JsonValue v) return 0;
        if (v.TryGetValue<long>(out var l)) return l;
        if (v.TryGetValue<double>(out var d)) return (long)d;
        if (v.TryGetValue<int>(out var i)) return i;
        return 0;
    }
    private static double Dbl(JsonNode? n, double def = 0) => n is JsonValue v && v.TryGetValue<double>(out var d) ? d : n is JsonValue w && w.TryGetValue<long>(out var l) ? l : def;
    private static List<string> Strs(JsonNode? n) => n is JsonArray a ? a.Select(x => x?.ToString() ?? "").ToList() : new();
    private static int I(JsonObject o, string k, int def) => o[k] != null ? (int)Num(o[k]) : def;
    private static string Str(JsonNode? n) => n is JsonValue v && v.TryGetValue<string>(out var s) ? s : "";

    private bool Merge(JsonObject o)
    {
        var changed = false;
        lock (_lock)
            foreach (var g in Groups)
            {
                if (o[g] is not JsonObject j) continue;
                var m = _doc[g];
                foreach (var (id, node) in j)
                {
                    if (node is not JsonObject v) continue;
                    var u = Num(v["u"]);
                    if (m.TryGetValue(id, out var old) && Num(old["u"]) >= u) continue;
                    m[id] = JsonNode.Parse(v.ToJsonString())!.AsObject();
                    changed = true;
                }
            }
        return changed;
    }

    private List<KeyValuePair<string, JsonObject>> Live(string g) => _doc[g].Where(kv => Num(kv.Value["d"]) != 1).ToList();

    private void Publish()
    {
        lock (_lock)
        {
            var cfg = _doc["cfg"].TryGetValue("g", out var c) && Num(c["d"]) != 1 ? c : null;
            int CI(string k, int def) => cfg != null && cfg[k] != null ? (int)Num(cfg[k]) : def;
            State = new BodyState
            {
                Foods = Live("fd").Select(kv => new Food(kv.Key, Str(kv.Value["n"]), Str(kv.Value["b"]), kv.Value["s"] != null ? (int)Num(kv.Value["s"]) : 100, Nut.Of(kv.Value["v"]))).OrderBy(f => f.Name, StringComparer.CurrentCultureIgnoreCase).ToList(),
                Entries = Live("lg").Select(kv => new Entry(kv.Key, Str(kv.Value["d"]), (int)Num(kv.Value["m"]), Num(kv.Value["t"]), Str(kv.Value["n"]), Dbl(kv.Value["g"]), Nut.Of(kv.Value["v"]), Str(kv.Value["f"]))).OrderBy(e => e.Ts).ToList(),
                Slots = Live("sl").Select(kv =>
                {
                    var items = new List<PlanItem>();
                    if (kv.Value["it"] is JsonArray a)
                        foreach (var x in a.OfType<JsonObject>()) items.Add(new PlanItem(Str(x["f"]), Str(x["n"]), Dbl(x["g"]), Nut.Of(x["v"])));
                    return new Slot(kv.Key, (int)Num(kv.Value["w"]), (int)Num(kv.Value["h"]), (int)Num(kv.Value["m"]), Str(kv.Value["l"]), items, Num(kv.Value["tr"]) == 1,
                        Strs(kv.Value["tx"]), Strs(kv.Value["pr"]), (int)Num(kv.Value["aq"]));
                }).OrderBy(s => s.Dow).ThenBy(s => s.Minute).ToList(),
                Weights = Live("wt").Select(kv => new Weigh(kv.Key, (int)Num(kv.Value["k"]))).Where(w => w.Kg10 > 0).OrderBy(w => w.Day, StringComparer.Ordinal).ToList(),
                Goals = cfg == null ? new Goals() : new Goals(CI("k", 2200), CI("p", 140), CI("c", 250), CI("f", 70), CI("fi", 30), CI("gw", 0), CI("h", 0), CI("sx", 0), CI("a", 0), CI("ac", 1), CI("wa", 2000)),
                Routines = Live("rt").Select(kv => new Routine(kv.Key, Str(kv.Value["n"]), (int)Num(kv.Value["o"]))).OrderBy(x => x.Order).ThenBy(x => x.Name).ToList(),
                Exercises = Live("ex").Select(kv => new Exercise(kv.Key, Str(kv.Value["r"]), Str(kv.Value["n"]), I(kv.Value, "s", 3), I(kv.Value, "lo", 8), I(kv.Value, "hi", 12), I(kv.Value, "st", 25), I(kv.Value, "rs", 90), (int)Num(kv.Value["o"]))).OrderBy(x => x.Order).ToList(),
                Sets = Live("ws").Select(kv => new GymSet(kv.Key, Str(kv.Value["d"]), Str(kv.Value["e"]), Str(kv.Value["n"]), (int)Num(kv.Value["r"]), (int)Num(kv.Value["k"]), Num(kv.Value["t"]))).OrderBy(x => x.Ts).ToList(),
                Water = Live("wa").ToDictionary(kv => kv.Key, kv => (int)Num(kv.Value["ml"])),
                TrainMask = _doc["cfg"].TryGetValue("tr", out var tr) && Num(tr["d"]) != 1 && tr["m"] != null ? (int)Num(tr["m"]) : 0b0011111,
            };
        }
        _r.Raise();
    }

    private JsonObject ToJson()
    {
        lock (_lock)
        {
            var o = new JsonObject();
            foreach (var g in Groups)
            {
                var j = new JsonObject();
                foreach (var (id, v) in _doc[g]) j[id] = JsonNode.Parse(v.ToJsonString());
                o[g] = j;
            }
            return o;
        }
    }

    private void Save()
    {
        try
        {
            Directory.CreateDirectory(Settings.Dir);
            var tmp = _file + ".part";
            File.WriteAllText(tmp, ToJson().ToJsonString());
            File.Move(tmp, _file, true);
        }
        catch (Exception) { }
    }

    private void Put(string g, string id, JsonObject rec)
    {
        rec["u"] = Now;
        _doc[g][id] = rec;
    }

    private void Del(string g, string id)
    {
        if (_doc[g].TryGetValue(id, out var v)) { var c = JsonNode.Parse(v.ToJsonString())!.AsObject(); c["d"] = 1; c["u"] = Now; _doc[g][id] = c; }
    }

    private void Mutate(Action f)
    {
        lock (_lock) f();
        Publish();
        Save();
        _debounce?.Cancel();
        var cts = _debounce = new CancellationTokenSource();
        _ = Task.Run(async () => { try { await Task.Delay(1200, cts.Token); await Push(); } catch (Exception) { } });
    }

    // ---------------------------------------------------------------- sincronizzazione

    public async Task<bool> SyncServer()
    {
        var baseUrl = _r.S.HttpBase();
        if (baseUrl == null || _r.S.Token.Length == 0) return false;
        _http ??= new HttpClient { Timeout = TimeSpan.FromSeconds(20) };
        try
        {
            using var req = new HttpRequestMessage(HttpMethod.Post, baseUrl + "/api/body") { Content = new StringContent(ToJson().ToJsonString(), Encoding.UTF8, "application/json") };
            req.Headers.Authorization = new System.Net.Http.Headers.AuthenticationHeaderValue("Bearer", _r.S.Token);
            using var resp = await _http.SendAsync(req);
            if (!resp.IsSuccessStatusCode) return false;
            if (JsonNode.Parse(await resp.Content.ReadAsStringAsync()) is JsonObject doc && Merge(doc)) { Publish(); Save(); }
            return true;
        }
        catch (Exception) { return false; }
    }

    private void Broadcast()
    {
        var doc = ToJson();
        if (doc.ToJsonString().Length < 400_000) _r.Send(Proto.NewMsg("body", ("doc", doc)));
    }

    public async Task Push() { await SyncServer(); Broadcast(); }

    public void OnRemote(JsonObject? doc) { if (doc != null && Merge(doc)) { Publish(); Save(); } }

    public void Start()
    {
        _ = Task.Run(async () =>
        {
            await Task.Delay(5000);
            while (true)
            {
                try { await Push(); } catch (Exception) { }
                await Task.Delay(TimeSpan.FromMinutes(5));
            }
        });
    }

    // ---------------------------------------------------------------- operazioni

    private static string NewId() => Guid.NewGuid().ToString("N")[..12];

    public string SaveFood(Food f)
    {
        var id = f.Id.Length > 0 ? f.Id : NewId();
        Mutate(() => Put("fd", id, new JsonObject { ["n"] = f.Name.Trim(), ["b"] = f.Brand.Trim(), ["s"] = f.Serving, ["v"] = f.Per100.ToJson() }));
        return id;
    }

    public void RemoveFood(string id) => Mutate(() => Del("fd", id));

    public void AddEntry(string day, int meal, string name, double grams, Nut n, string foodId = "") =>
        Mutate(() => Put("lg", NewId(), new JsonObject { ["d"] = day, ["m"] = meal, ["t"] = Now, ["n"] = name, ["g"] = grams, ["v"] = n.ToJson(), ["f"] = foodId }));

    public void RemoveEntry(string id) => Mutate(() => Del("lg", id));

    public void SetGrams(Entry e, double grams)
    {
        if (grams <= 0) return;
        var food = State.Foods.FirstOrDefault(f => f.Id == e.FoodId);
        var n = food != null ? food.Per100 * (grams / 100.0) : e.Grams > 0 ? e.N * (grams / e.Grams) : e.N;
        Mutate(() => Put("lg", e.Id, new JsonObject { ["d"] = e.Day, ["m"] = e.Meal, ["t"] = e.Ts, ["n"] = e.Name, ["g"] = grams, ["v"] = n.ToJson(), ["f"] = e.FoodId }));
    }

    private static JsonObject SlotJson(Slot s)
    {
        var o = new JsonObject
        {
            ["w"] = s.Dow, ["h"] = s.Minute, ["m"] = s.Meal, ["l"] = s.Label, ["tr"] = s.Train ? 1 : 0,
            ["it"] = new JsonArray(s.Items.Select(i => (JsonNode)new JsonObject { ["f"] = i.FoodId, ["n"] = i.Name, ["g"] = i.Grams, ["v"] = i.N.ToJson() }).ToArray()),
        };
        if (s.Text is { Count: > 0 }) o["tx"] = new JsonArray(s.Text.Select(x => (JsonNode)JsonValue.Create(x)!).ToArray());
        if (s.Prep is { Count: > 0 }) o["pr"] = new JsonArray(s.Prep.Select(x => (JsonNode)JsonValue.Create(x)!).ToArray());
        if (s.Water > 0) o["aq"] = s.Water;
        return o;
    }

    public void RemoveSlot(string id) => Mutate(() => Del("sl", id));

    public void LogSlot(Slot s, string day) => Mutate(() =>
    {
        foreach (var i in s.Items) Put("lg", NewId(), new JsonObject { ["d"] = day, ["m"] = s.Meal, ["t"] = Now, ["n"] = i.Name, ["g"] = i.Grams, ["v"] = i.N.ToJson(), ["f"] = i.FoodId });
    });

    public void SetWeight(string day, int kg10) => Mutate(() => Put("wt", day, new JsonObject { ["k"] = kg10 }));
    public void ClearWeight(string day) => Mutate(() => Del("wt", day));

    public void SaveGoals(Goals g) => Mutate(() => Put("cfg", "g", new JsonObject
    {
        ["k"] = g.Kcal, ["p"] = g.P, ["c"] = g.C, ["f"] = g.F, ["fi"] = g.Fiber, ["gw"] = g.GoalKg10, ["h"] = g.Height, ["sx"] = g.Sex, ["a"] = g.Age, ["ac"] = g.Act, ["wa"] = g.Water,
    }));

    // ---------------------------------------------------------------- acqua e palestra

    public void AddWater(string day, int ml) => Mutate(() => Put("wa", day, new JsonObject { ["ml"] = Math.Max(0, (State.Water.TryGetValue(day, out var v) ? v : 0) + ml) }));
    public void SetTrainMask(int m) => Mutate(() => Put("cfg", "tr", new JsonObject { ["m"] = m }));

    public string SaveRoutine(Routine r)
    {
        var id = r.Id.Length > 0 ? r.Id : NewId();
        var order = r.Id.Length > 0 ? r.Order : (State.Routines.Count > 0 ? State.Routines.Max(x => x.Order) + 1 : 0);
        Mutate(() => Put("rt", id, new JsonObject { ["n"] = r.Name, ["o"] = order }));
        return id;
    }
    public void RemoveRoutine(string id) => Mutate(() => { Del("rt", id); foreach (var e in State.Exercises.Where(x => x.Routine == id)) Del("ex", e.Id); });

    private static JsonObject ExJson(Exercise e, int order) => new()
    {
        ["r"] = e.Routine, ["n"] = e.Name, ["s"] = e.Sets, ["lo"] = e.Lo, ["hi"] = e.Hi, ["st"] = e.Step10, ["rs"] = e.Rest, ["o"] = order,
    };
    public void SaveExercise(Exercise e)
    {
        var id = e.Id.Length > 0 ? e.Id : NewId();
        var mine = State.Exercises.Where(x => x.Routine == e.Routine).ToList();
        var order = e.Id.Length > 0 ? e.Order : (mine.Count > 0 ? mine.Max(x => x.Order) + 1 : 0);
        Mutate(() => Put("ex", id, ExJson(e, order)));
    }
    public void RemoveExercise(string id) => Mutate(() => Del("ex", id));
    public void AddSet(string day, Exercise e, int reps, int kg10) =>
        Mutate(() => Put("ws", NewId(), new JsonObject { ["d"] = day, ["e"] = e.Id, ["n"] = e.Name, ["r"] = reps, ["k"] = kg10, ["t"] = Now }));
    public void UpdateSet(GymSet s, int reps, int kg10) =>
        Mutate(() => Put("ws", s.Id, new JsonObject { ["d"] = s.Day, ["e"] = s.Ex, ["n"] = s.Name, ["r"] = reps, ["k"] = kg10, ["t"] = s.Ts }));
    public void RemoveSet(string id) => Mutate(() => Del("ws", id));
}
