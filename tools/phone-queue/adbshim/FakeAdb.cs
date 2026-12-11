// FakeAdb: a stand-in "real adb" for test-shim.ps1. Answers the shim's questions from environment variables and
// reports the input it was finally asked to send, so the shim's focus guard can be tested with no phone.
//   FAKE_WINDOW      text returned for `shell dumpsys window`
//   FAKE_ACTIVITIES  text returned for `shell dumpsys activity activities`
//   devices -l       one plain test device
//   anything else    prints "SENT <args>" and exits 0
using System;

static class FakeAdb
{
    static int Main(string[] args)
    {
        string joined = string.Join(" ", args);
        if (joined.StartsWith("devices")) { Console.WriteLine("List of devices attached"); Console.WriteLine("TESTSERIAL device product:x model:TEST_PHONE device:x"); return 0; }
        if (joined.Contains("dumpsys window")) { Console.WriteLine(Environment.GetEnvironmentVariable("FAKE_WINDOW") ?? ""); return 0; }
        if (joined.Contains("dumpsys activity activities")) { Console.WriteLine(Environment.GetEnvironmentVariable("FAKE_ACTIVITIES") ?? ""); return 0; }
        Console.WriteLine("SENT " + joined);
        return 0;
    }
}
