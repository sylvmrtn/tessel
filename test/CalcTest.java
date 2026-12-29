package app.tessel;

/** Run by test.sh with -ea. */
public class CalcTest {
    static void is(String in, String want) {
        String got = Calc.eval(in);
        assert want == null ? got == null : want.equals(got) : in + " -> " + got;
    }

    public static void main(String[] a) {
        is("2+3*4", "14");
        is("(1+2)x3", "9");
        is("10 / 4", "2,5");
        is("1,5×2", "3");
        is("-3+1", "-2");
        is("200*15%", "30");
        is("0.1+0.2", "0,3");
        is("12", null);      // a number alone is not a calculation
        is("06 12 34 56", null);
        is("2+", null);
        is("(3", null);
        is("1/0", null);
        is("abc", null);
        String[] in = {"5", "90s", "5min", "5 m", "1h", "1h30", "2:30", "3m20", "", "abc", "30h", "0"};
        int[] want = {300, 90, 300, 300, 3600, 5400, 150, 200, 0, 0, 0, 0};
        for (int i = 0; i < in.length; i++) assert Calc.seconds(in[i]) == want[i] : in[i] + " -> " + Calc.seconds(in[i]);
        assert Calc.duration(5400).equals("1 h 30 min") : Calc.duration(5400);
        assert Calc.duration(90).equals("1 min 30 s") : Calc.duration(90);
        System.out.println("CalcTest OK");
    }
}
