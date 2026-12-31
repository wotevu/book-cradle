# Speaks for Book Cradle with the voices of Windows. One order per line comes in, what happened goes out;
# texts and names are Base64. It ends when the app does.
param([switch]$Silent)
$code = @'
using System;
using System.Collections.Generic;
using System.Security;
using System.Speech.Synthesis;
using System.Text;

public static class CradleVoice
{
    static readonly object Turn = new object();
    static readonly Dictionary<Prompt, string> Ids = new Dictionary<Prompt, string>();

    static void Tell(string line)
    {
        lock (Turn) { Console.Out.WriteLine(line); Console.Out.Flush(); }
    }

    static string Plain(string s) { return Encoding.UTF8.GetString(Convert.FromBase64String(s)); }

    static string Id(Prompt p, bool last)
    {
        lock (Ids)
        {
            string id;
            Ids.TryGetValue(p, out id);
            if (last) Ids.Remove(p);
            return id;
        }
    }

    public static void Run(bool silent)
    {
        var v = new SpeechSynthesizer();
        if (silent) v.SetOutputToNull(); else v.SetOutputToDefaultAudioDevice();
        v.SpeakStarted += (o, e) => { Tell("started " + Id(e.Prompt, false)); };
        v.SpeakCompleted += (o, e) =>
        {
            var id = Id(e.Prompt, true);
            if (!e.Cancelled) Tell((e.Error == null ? "finished " : "failed ") + id);
        };
        var pitch = 0;
        string line;
        while ((line = Console.In.ReadLine()) != null)
        {
            var w = line.Split(' ');
            if (w[0] == "say" || w[0] == "silence")
            {
                var inner = w[0] == "silence"
                    ? "<break time='" + w[2] + "ms'/>"
                    : "<prosody pitch='" + (pitch < 0 ? "" : "+") + pitch + "%'>" + SecurityElement.Escape(Plain(w[2])) + "</prosody>";
                var p = new Prompt(
                    "<speak version='1.0' xmlns='http://www.w3.org/2001/10/synthesis' xml:lang='" + v.Voice.Culture.Name + "'>" + inner + "</speak>",
                    SynthesisTextFormat.Ssml);
                lock (Ids) Ids[p] = w[1];
                v.SpeakAsync(p);
            }
            else if (w[0] == "quiet") v.SpeakAsyncCancelAll();
            else if (w[0] == "tune")
            {
                v.Rate = int.Parse(w[1]);
                pitch = int.Parse(w[2]);
                v.Volume = int.Parse(w[3]);
                if (w.Length > 4 && w[4] != "")
                    try { v.SelectVoice(Plain(w[4])); } catch (ArgumentException) { }
            }
            else if (w[0] == "voices")
            {
                foreach (var i in v.GetInstalledVoices())
                    if (i.Enabled)
                        Tell("voice " + Convert.ToBase64String(Encoding.UTF8.GetBytes(i.VoiceInfo.Name)) + " " + i.VoiceInfo.Culture.Name);
                Tell("voices");
            }
        }
        v.Dispose();
    }
}
'@
Add-Type -TypeDefinition $code -ReferencedAssemblies System.Speech
[CradleVoice]::Run($Silent)
