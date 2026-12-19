"""Luma business settings / business-hours regression fixtures (no service calls)."""
from pathlib import Path
import shutil
import subprocess
import tempfile
import unittest

BUSINESS = Path(__file__).resolve().parents[2] / "TMessagesProj/src/main/java/org/telegram/ui/Business"


class BusinessRegressions(unittest.TestCase):
    def test_sends_the_validated_address(self):
        src = (BUSINESS / "LocationActivity.java").read_text()
        save = src.split("private void processDone()", 1)[1]
        self.assertIn("submittedAddress = address == null ? \"\" : address.trim();", save)
        self.assertIn("submittedAddress.length() > MAX_NAME_LENGTH", save)
        self.assertIn("req.address = submittedAddress;", save)
        self.assertIn("userFull.business_location.address = submittedAddress;", save)

    def test_bot_submission_is_guarded_until_every_request_finishes(self):
        src = (BUSINESS / "ChatbotsActivity.java").read_text()
        save = src.split("private void processDone()", 1)[1]
        self.assertIn("if (doneButton.isLoading()) return;", save)
        self.assertLess(save.index("doneButton.setLoading(true, true)"),
                        save.index("getConnectionsManager().sendRequest"))
        self.assertIn("if (++requestsFinished[0] == requests.size() && doneButton != null)", save)

    def test_failed_loads_are_not_marked_as_fresh(self):
        timezone = (BUSINESS / "TimezonesController.java").read_text()
        self.assertIn("loaded = err == null && (res instanceof TLRPC.TL_help_timezonesList", timezone)
        self.assertIn("hasCachedTimezones && res instanceof TLRPC.TL_help_timezonesListNotModified", timezone)
        controller = (BUSINESS / "BusinessChatbotController.java").read_text()
        self.assertIn("if (err == null && res instanceof TL_account.connectedBots)", controller)
        failed = controller.split("if (err == null && res instanceof TL_account.connectedBots)", 1)[1].split("}", 1)[1].split("}));", 1)[0]
        self.assertNotIn("value =", failed)
        self.assertNotIn("loaded = true", failed)
        self.assertNotIn("lastTime =", failed)

    @unittest.skipUnless(shutil.which("java"), "Java is required to run the extracted production code")
    def test_timezone_conversion_uses_exact_inclusive_boundaries(self):
        src = (BUSINESS / "OpeningHoursActivity.java").read_text()
        statements = src[src.index("    public static ArrayList<TL_account.TL_businessWeeklyOpen> adaptWeeklyOpen"):
                         src.index("    public static ArrayList<Period>[] getDaysHours")]
        with tempfile.TemporaryDirectory() as temp_dir:
            runner = Path(temp_dir, "BusinessHoursRegression.java")
            runner.write_text("""import java.util.*;
public class BusinessHoursRegression {
    static class TL_account {
        static class TL_businessWeeklyOpen { int start_minute, end_minute; }
    }
""" + statements + """
    static void check(int start, int end, int offset, String expected) {
        TL_account.TL_businessWeeklyOpen period = new TL_account.TL_businessWeeklyOpen();
        period.start_minute = start;
        period.end_minute = end;
        ArrayList<TL_account.TL_businessWeeklyOpen> source = new ArrayList<>();
        source.add(period);
        StringJoiner joined = new StringJoiner(" ");
        for (TL_account.TL_businessWeeklyOpen part : adaptWeeklyOpen(source, offset)) {
            joined.add(part.start_minute + ":" + part.end_minute);
        }
        if (!expected.equals(joined.toString()) || source.get(0).start_minute != start ||
                source.get(0).end_minute != end) throw new AssertionError(joined.toString());
    }
    public static void main(String[] args) {
        check(0, 1439, -120, "0:1319 9960:10079"); // Monday business day starts on Sunday locally
        check(9990, 10050, 60, "0:30 10050:10079"); // Sunday overnight, inclusive
        check(10020, 10079, 120, "60:119"); // Entire interval moved to Monday
        check(9960, 10020, 60, "0:0 10020:10079"); // Closing at Monday 00:00 exactly
        check(0, 10079, 130, "0:10079"); // All week open
        check(540, 1020, 0, "540:1020"); // No conversion needed
    }
}
""")
            subprocess.run(["java", str(runner)], check=True)


if __name__ == "__main__":
    unittest.main()
