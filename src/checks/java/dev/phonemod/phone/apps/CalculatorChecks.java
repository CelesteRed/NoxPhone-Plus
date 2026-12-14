package dev.phonemod.phone.apps;

import java.math.BigDecimal;

public class CalculatorChecks {
   static CalculatorApp evaluate(String keys, String result) {
      CalculatorApp app = new CalculatorApp();
      for (char key : keys.toCharArray()) assert app.charTyped(key);
      assert app.display().equals(result) : keys + " returned " + app.display();
      return app;
   }

   public static void run() {
      evaluate("0.1+0.2=", "0.3");
      evaluate("2+3*4=", "20");
      evaluate("2+*4=", "8");
      evaluate("200+10%=", "220");
      evaluate("200*10%=", "20");
      evaluate("12/0=", "Error");
      evaluate("12/0=4-7=", "-3");
      CalculatorApp app = evaluate("128+1=", "129");
      assert app.conversion().isEmpty();
      app.nextMode();
      assert app.conversion().equals("2 stacks + 1");
      app.nextMode();
      assert app.conversion().equals("8 stacks + 1");
      app.nextMode();
      assert app.conversion().equals("16");
      app.nextMode();
      assert app.conversion().equals("1032");
      app.nextMode();
      assert app.conversion().isEmpty() && app.display().equals("129");
      app.enter("AC");
      app.enter("±");
      app.enter("9");
      assert app.display().equals("-9");
      assert CalculatorApp.convert(BigDecimal.valueOf(-9), true).intValueExact() == -2;
      assert CalculatorApp.convert(BigDecimal.valueOf(12), false).intValueExact() == 96;
      assert CalculatorApp.stacks(BigDecimal.valueOf(16), 16).equals("1 stack");
      System.out.println("PASS calculator, item stacks, negative coordinates and error recovery");
   }
}
