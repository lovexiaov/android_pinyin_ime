package cn.lovexiaov.lite.ime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.regex.Pattern;
import org.junit.Test;

public class QuickRuleTranslatorTest {
  @Test public void amountToChineseBasics() {
    assertEquals("壹仟贰佰叁拾肆", QuickRuleTranslator.amountToChinese("1234"));
    assertEquals("壹万零伍", QuickRuleTranslator.amountToChinese("10005"));
    assertEquals("贰拾万叁仟肆佰伍拾陆", QuickRuleTranslator.amountToChinese("203456"));
    assertEquals("零", QuickRuleTranslator.amountToChinese("0"));
    assertEquals("壹佰零壹", QuickRuleTranslator.amountToChinese("101"));
    assertNull(QuickRuleTranslator.amountToChinese("12a"));
    assertNull(QuickRuleTranslator.amountToChinese("1234567890123"));
  }

  @Test public void ruleTriggersAndFormats() {
    assertEquals("壹仟贰佰叁拾肆元整", QuickRuleTranslator.translate("R1234"));
    assertEquals("壹仟贰佰叁拾肆元整", QuickRuleTranslator.translate("r1234"));
    assertTrue(Pattern.matches("\\d{4}年\\d{1,2}月\\d{1,2}日 星期[日一二三四五六]",
        QuickRuleTranslator.translate("rq")));
    assertTrue(Pattern.matches("\\d{2}:\\d{2}", QuickRuleTranslator.translate("sj")));
    assertTrue(Pattern.matches("\\d{2}:\\d{2}:\\d{2}", QuickRuleTranslator.translate("sj:s")));
    assertNull(QuickRuleTranslator.translate("nihao"));
  }
}
