using Microsoft.UI.Xaml;
using Microsoft.UI.Xaml.Controls;

namespace Ponte;

/// <summary>
/// Palestra e acqua come su Android: schede con esercizi, carico da battere (doppia progressione), serie della giornata,
/// recupero a tempo, storico con massimale stimato; acqua del giorno e shaker proteico.
/// </summary>
public sealed partial class MainWindow
{
    private string _bdRt = "";
    private string _bdEx = "";
    private string? _bdEditEx;
    private readonly Dictionary<string, (string Kg, string Reps)> _bdInput = new();
    private string _bdNewName = "";
    private DateTime _bdRestEnd = DateTime.MinValue;
    private DispatcherTimer? _bdRestTimer;
    private TextBlock? _bdRestText;
    private Border? _bdRestPanel;

    private void BdRestTick()
    {
        var left = _bdRestEnd - DateTime.Now;
        if (left <= TimeSpan.Zero)
        {
            if (_bdRestPanel != null) _bdRestPanel.Visibility = Visibility.Collapsed;
            _bdRestTimer?.Stop();
            if (_bdRestEnd != DateTime.MinValue) { _bdRestEnd = DateTime.MinValue; _r.Notify.Show("Relay", "Recupero finito", "Prossima serie"); }
            return;
        }
        if (_bdRestPanel != null) _bdRestPanel.Visibility = Visibility.Visible;
        if (_bdRestText != null) _bdRestText.Text = $"{(int)left.TotalMinutes}:{left.Seconds:00}";
    }

    private static readonly string[] GymLibrary =
    {
        "Panca piana", "Panca inclinata manubri", "Croci ai cavi", "Chest press", "Dip", "Lat machine", "Trazioni", "Rematore bilanciere",
        "Rematore manubrio", "Pulley basso", "Squat", "Leg press", "Affondi", "Stacco rumeno", "Hip thrust", "Leg curl", "Leg extension",
        "Calf in piedi", "Military press", "Lento manubri", "Alzate laterali", "Face pull", "Curl bilanciere", "Curl manubri", "French press",
        "Push down ai cavi", "Crunch ai cavi", "Plank",
    };

    private static string Kg(int kg10) => (kg10 / 10.0).ToString("0.#", It);
    private static long Volume(IEnumerable<GymSet> s) => s.Sum(x => (long)x.Kg10 * x.Reps) / 10;

    /// <summary>La scheda di oggi: quella iniziata oggi, altrimenti la successiva a rotazione.</summary>
    private static Routine? GymToday(BodyState b, string today)
    {
        if (b.Routines.Count == 0) return null;
        var exR = b.Exercises.ToDictionary(e => e.Id, e => e.Routine);
        var started = b.Sets.LastOrDefault(s => s.Day == today);
        if (started != null && exR.TryGetValue(started.Ex, out var rid) && b.Routines.FirstOrDefault(r => r.Id == rid) is { } cur) return cur;
        var prev = b.Sets.LastOrDefault(s => string.CompareOrdinal(s.Day, today) < 0);
        if (prev == null || !exR.TryGetValue(prev.Ex, out var lid)) return b.Routines[0];
        var i = b.Routines.FindIndex(r => r.Id == lid);
        return b.Routines[(i + 1 + b.Routines.Count) % b.Routines.Count];
    }

    // ---------------------------------------------------------------- cruscotto

    private Border BdWater(BodyState b, string today)
    {
        var ml = b.Water.TryGetValue(today, out var v) ? v : 0;
        var goal = Math.Max(500, b.Goals.Water);
        var head = Cols("a*a", 8, IconBubble(Tab.Droplet), Semi("Acqua", 13, "LabelSecondary"), T($"{(ml / 1000.0).ToString("0.0", It)} / {(goal / 1000.0).ToString("0.0", It)} L", 16, "LabelPrimary", true));
        var acts = Cols("a**a", 8,
            Btn("−", () => _r.Bd.AddWater(today, -200)),
            Btn("+200 ml", () => _r.Bd.AddWater(today, 200), "PrimaryButton"),
            Btn("+400 ml", () => _r.Bd.AddWater(today, 400)),
            Btn("Shaker", () => { _r.Bd.AddEntry(today, 3, "Shaker proteico", 25, new Nut(380, 78, 6, 4, 6, 0, 0.4) * 0.25); _r.Bd.AddWater(today, 300); }));
        foreach (var c in acts.Children.OfType<Button>()) c.HorizontalAlignment = HorizontalAlignment.Stretch;
        return Panelled(VStack(12, head, Progress((double)ml / goal, B("AccentDefault"), 8, B("BgSunken")), acts), new Thickness(24));
    }

    private Button BdGymTile(BodyState b, string today)
    {
        var rt = GymToday(b, today);
        var done = b.Sets.Where(s => s.Day == today).ToList();
        var head = Cols("a*a", 8, IconBubble(Tab.Dumbbell), Semi(b.Training(today) ? "Allenamento di oggi" : "Riposo", 13, "LabelSecondary"),
            done.Count > 0 ? T($"{done.Count} serie · {Volume(done)} kg", 13, "AccentDefault") : null);
        var p = VStack(8, head);
        if (rt == null) p.Children.Add(T("Nessuna scheda", 20, "LabelPrimary", true));
        else
        {
            p.Children.Add(T(rt.Name, 20, "LabelPrimary", true));
            foreach (var e in b.Exercises.Where(x => x.Routine == rt.Id).Take(5))
            {
                var t = Target.Of(e, b.Sets, today);
                var right = T(t.Kg10 > 0 ? $"{Kg(t.Kg10)} kg × {t.Reps}" : $"{e.Sets} × {e.Lo}–{e.Hi}", 15, t.Up ? "AccentDefault" : "LabelTertiary");
                p.Children.Add(Cols("*a", 12, T(e.Name, 15), right));
            }
        }
        return BdTile(p, () => { if (rt != null) { _bdRt = rt.Id; BdGo("rt"); } else BdGo("gym"); }, "Palestra");
    }

    // ---------------------------------------------------------------- schede

    private void BdGym(StackPanel h)
    {
        var b = _r.Bd.State;
        var today = BodyStore.DayKey();
        var exR = b.Exercises.ToDictionary(e => e.Id, e => e.Routine);
        h.Children.Add(BackRow("Corpo", "Palestra", () => BdGo(null)));
        foreach (var rt in b.Routines)
        {
            var r = rt;
            var ex = b.Exercises.Where(x => x.Routine == r.Id).Select(x => x.Name).ToList();
            var last = b.Sets.LastOrDefault(s => exR.TryGetValue(s.Ex, out var id) && id == r.Id)?.Day;
            var p = VStack(4,
                Cols("*a", 8, T(r.Name, 20, "LabelPrimary", true), T(last == null ? "" : last == today ? "Oggi" : BodyStore.KeyTime(last).ToString("ddd d MMM", It), 13, "LabelTertiary")),
                T(ex.Count > 0 ? string.Join(" · ", ex) : "Vuota", 13, "LabelSecondary"));
            h.Children.Add(BdTile(p, () => { _bdRt = r.Id; BdGo("rt"); }, r.Name));
        }
        var name = new TextBox { PlaceholderText = "Nuova scheda", Text = _bdNewName };
        name.TextChanged += (_, _) => _bdNewName = name.Text;
        h.Children.Add(Panelled(Cols("*a", 10, name, Btn("Crea", () =>
        {
            if (string.IsNullOrWhiteSpace(_bdNewName)) return;
            _bdRt = _r.Bd.SaveRoutine(new Routine("", _bdNewName.Trim(), 0));
            _bdNewName = "";
            BdGo("rt");
        }, "PrimaryButton"))));

        var sessions = b.Sets.GroupBy(s => s.Day).OrderByDescending(g => g.Key, StringComparer.Ordinal).Take(8).ToList();
        if (sessions.Count > 0)
        {
            var p = VStack(8, Semi("Sessioni", 13, "LabelSecondary"));
            foreach (var g in sessions)
            {
                var rn = exR.TryGetValue(g.First().Ex, out var id) ? b.Routines.FirstOrDefault(x => x.Id == id)?.Name ?? "" : "";
                p.Children.Add(Cols("a*a", 16, T(BodyStore.KeyTime(g.Key).ToString("ddd d MMM", It), 15), T(rn, 15, "LabelSecondary"), T($"{g.Count()} serie · {Volume(g)} kg", 13, "LabelTertiary")));
            }
            h.Children.Add(Panelled(p, new Thickness(24)));
        }
        var best = b.Sets.GroupBy(s => Target.Key(s.Name)).Select(g => g.MaxBy(x => x.E1rm)!).OrderBy(x => x.Name).ToList();
        if (best.Count > 0)
        {
            var p = VStack(4, Semi("Record", 13, "LabelSecondary"));
            foreach (var s in best)
            {
                var n = s.Name;
                p.Children.Add(Bare(Cols("*aa", 16, T(n, 15), T($"{Kg(s.Kg10)} × {s.Reps}", 15, "LabelSecondary"), T($"1RM {Math.Round(s.E1rm)}", 13, "AccentDefault")), () => { _bdEx = n; BdGo("exh"); }, n, 8));
            }
            h.Children.Add(Panelled(p, new Thickness(24)));
        }
    }

    // ---------------------------------------------------------------- allenamento

    private void BdWorkout(StackPanel h)
    {
        var b = _r.Bd.State;
        var rt = b.Routines.FirstOrDefault(r => r.Id == _bdRt);
        if (rt == null) { BdGym(h); return; }
        var today = BodyStore.DayKey();
        h.Children.Add(BackRow("Palestra", rt.Name, () => BdGo("gym")));

        _bdRestText = T("", 25, "AccentDefault", true);
        _bdRestPanel = Panelled(Cols("*aaa", 10, T("Recupero", 15, "LabelSecondary"), _bdRestText,
            Btn("+30 s", () => { _bdRestEnd = _bdRestEnd.AddSeconds(30); BdRestTick(); }), Btn("Salta", () => _bdRestEnd = DateTime.MinValue, "TertiaryButton")));
        _bdRestPanel.Visibility = Visibility.Collapsed;
        h.Children.Add(_bdRestPanel);
        if (_bdRestTimer == null)
        {
            _bdRestTimer = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(500) };
            _bdRestTimer.Tick += (_, _) => BdRestTick();
        }
        BdRestTick();
        if (_bdRestEnd > DateTime.Now) _bdRestTimer.Start();

        foreach (var e0 in b.Exercises.Where(x => x.Routine == rt.Id))
        {
            var e = e0;
            var t = Target.Of(e, b.Sets, today);
            var mine = b.Sets.Where(s => s.Day == today && Target.Key(s.Name) == Target.Key(e.Name)).ToList();
            var p = VStack(10);
            var title = Bare(VStack(2, T(e.Name, 20, "LabelPrimary", true), T($"{e.Sets} × {e.Lo}–{e.Hi}", 13, "LabelTertiary")), () => { _bdEx = e.Name; BdGo("exh"); }, e.Name, 8);
            p.Children.Add(Cols("*a", 8, title, Btn(_bdEditEx == e.Id ? "Chiudi" : "Modifica", () => { _bdEditEx = _bdEditEx == e.Id ? null : e.Id; RenderBody(); }, "TertiaryButton")));
            p.Children.Add(Cols("**", 12,
                BdStat("Oggi", t.Kg10 > 0 ? $"{Kg(t.Kg10)} kg × {t.Reps}" : $"{e.Lo}–{e.Hi} rip.", t.Up ? C("AccentDefault") : null),
                t.LastDay != null ? BdStat(BodyStore.KeyTime(t.LastDay).ToString("ddd d MMM", It), string.Join("  ", t.Last.Select(x => $"{Kg(x.Kg10)}×{x.Reps}"))) : null));
            for (var k = 0; k < mine.Count; k++)
            {
                var s = mine[k];
                p.Children.Add(Cols("a*aa", 12, T($"{k + 1}", 15, "LabelTertiary"), T($"{Kg(s.Kg10)} kg", 16, "LabelPrimary", true),
                    T($"× {s.Reps}", 16, s.Reps >= e.Hi ? "AccentDefault" : "LabelPrimary", true), Btn("Elimina", () => _r.Bd.RemoveSet(s.Id), "TertiaryButton")));
            }
            var prev = mine.LastOrDefault();
            if (!_bdInput.TryGetValue(e.Id, out var inp)) inp = (Kg(prev?.Kg10 ?? t.Kg10), (prev?.Reps ?? t.Reps).ToString(It));
            var kg = new TextBox { Header = "kg", Text = inp.Kg };
            var reps = new TextBox { Header = "Ripetizioni", Text = inp.Reps };
            kg.TextChanged += (_, _) => _bdInput[e.Id] = (kg.Text, reps.Text);
            reps.TextChanged += (_, _) => _bdInput[e.Id] = (kg.Text, reps.Text);
            var add = Btn(mine.Count >= e.Sets ? "Serie in più" : $"Serie {mine.Count + 1} di {e.Sets}", () =>
            {
                var kv = BdParse(kg.Text); var rv = BdParse(reps.Text);
                if (kv == null || rv == null || rv < 1) return;
                _bdInput.Remove(e.Id);
                _bdRestEnd = DateTime.Now.AddSeconds(e.Rest);
                _bdRestTimer?.Start();
                _r.Bd.AddSet(today, e, (int)Math.Round(rv.Value), (int)Math.Round(kv.Value * 10));
            }, mine.Count >= e.Sets ? "SecondaryButton" : "PrimaryButton");
            add.VerticalAlignment = VerticalAlignment.Bottom;
            p.Children.Add(Cols("**a", 10, kg, reps, add));
            if (_bdEditEx == e.Id) p.Children.Add(BdExForm(e));
            h.Children.Add(Panelled(p, new Thickness(24)));
        }
        var nw = new Exercise("", rt.Id, "", 3, 8, 12, 25, 90, 0);
        h.Children.Add(Panelled(VStack(10, Semi("Aggiungi esercizio", 13, "LabelSecondary"), BdExForm(nw)), new Thickness(24)));
        var del = Btn("Elimina scheda", () => { _r.Bd.RemoveRoutine(rt.Id); BdGo("gym"); }, "TertiaryButton");
        del.HorizontalAlignment = HorizontalAlignment.Center;
        h.Children.Add(del);
    }

    private StackPanel BdExForm(Exercise e)
    {
        var name = new TextBox { Header = "Esercizio", Text = e.Name };
        TextBox Num(string header, int v) => new() { Header = header, Text = v.ToString(It) };
        var sets = Num("Serie", e.Sets); var lo = Num("Ripetizioni da", e.Lo); var hi = Num("a", e.Hi);
        var step = new TextBox { Header = "Aumento (kg)", Text = Kg(e.Step10) };
        var rest = Num("Recupero (s)", e.Rest);
        var p = VStack(10, name);
        if (e.Id.Length == 0)
        {
            var used = _r.Bd.State.Exercises.Where(x => x.Routine == e.Routine).Select(x => Target.Key(x.Name)).ToHashSet();
            p.Children.Add(ChipScroll(GymLibrary.Where(x => !used.Contains(Target.Key(x))).Select(x => (UIElement)Chip(x, false, () => name.Text = x))));
        }
        p.Children.Add(Cols("*****", 8, sets, lo, hi, step, rest));
        int I(TextBox t, int def) => BdParse(t.Text) is { } d ? (int)Math.Round(d) : def;
        var save = Btn(e.Id.Length == 0 ? "Aggiungi" : "Salva", () =>
        {
            if (string.IsNullOrWhiteSpace(name.Text)) return;
            var l = Math.Max(1, I(lo, e.Lo));
            _r.Bd.SaveExercise(e with
            {
                Name = name.Text.Trim(), Sets = Math.Clamp(I(sets, e.Sets), 1, 10), Lo = l, Hi = Math.Max(l, I(hi, e.Hi)),
                Step10 = BdParse(step.Text) is { } st ? Math.Max(5, (int)Math.Round(st * 10)) : e.Step10, Rest = Math.Clamp(I(rest, e.Rest), 15, 600),
            });
            _bdEditEx = null;
        }, "PrimaryButton");
        var row = HStack(8, save);
        if (e.Id.Length > 0) row.Children.Add(Btn("Elimina", () => { _r.Bd.RemoveExercise(e.Id); _bdEditEx = null; }));
        p.Children.Add(row);
        return p;
    }

    // ---------------------------------------------------------------- storico

    private void BdExHistory(StackPanel h)
    {
        var b = _r.Bd.State;
        var byDay = b.Sets.Where(s => Target.Key(s.Name) == Target.Key(_bdEx)).GroupBy(s => s.Day).OrderBy(g => g.Key, StringComparer.Ordinal).ToList();
        h.Children.Add(BackRow("Palestra", _bdEx, () => BdGo(_bdRt.Length > 0 ? "rt" : "gym")));
        var pts = byDay.Select(g => new Weigh(g.Key, (int)Math.Round(g.Max(x => x.E1rm) * 10))).ToList();
        var top = byDay.SelectMany(g => g).MaxBy(x => x.Kg10);
        var p = VStack(16, Cols("***", 12,
            BdStat("Carico massimo", top != null ? $"{Kg(top.Kg10)} kg × {top.Reps}" : "—"),
            BdStat("1RM stimato", pts.Count > 0 ? $"{Math.Round(pts.Max(x => x.Kg))} kg" : "—", C("AccentDefault")),
            BdStat("Sessioni", byDay.Count.ToString(It))));
        if (pts.Count > 1) p.Children.Add(BdWeightChart(pts, 0, 0, 160));
        h.Children.Add(Panelled(p, new Thickness(24)));
        foreach (var g in Enumerable.Reverse(byDay))
            h.Children.Add(Panelled(Cols("a*", 16, T(BodyStore.KeyTime(g.Key).ToString("ddd d MMM", It), 15, "LabelPrimary", true),
                T(string.Join("   ", g.OrderBy(x => x.Ts).Select(x => $"{Kg(x.Kg10)}×{x.Reps}")), 15, "LabelSecondary"))));
    }
}
