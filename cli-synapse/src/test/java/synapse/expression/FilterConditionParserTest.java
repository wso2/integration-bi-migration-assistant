/*
 *  Copyright (c) 2026, WSO2 LLC. (http://www.wso2.com).
 *
 *  WSO2 LLC. licenses this file to you under the Apache License,
 *  Version 2.0 (the "License"); you may not use this file except
 *  in compliance with the License.
 *  You may obtain a copy of the License at
 *
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing,
 *  software distributed under the License is distributed on an
 *  "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 *  KIND, either express or implied.  See the License for the
 *  specific language governing permissions and limitations
 *  under the License.
 */
package synapse.expression;

import org.jetbrains.annotations.NotNull;
import org.testng.annotations.DataProvider;
import org.testng.annotations.Test;
import synapse.expression.FilterConditionParser.Condition;
import synapse.expression.FilterConditionParser.Condition.Binary;
import synapse.expression.FilterConditionParser.Condition.Compare;
import synapse.expression.FilterConditionParser.Condition.Constant;
import synapse.expression.FilterConditionParser.Condition.Not;
import synapse.expression.FilterConditionParser.Condition.Truthy;

import java.util.Optional;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertTrue;

public class FilterConditionParserTest {

    @Test(dataProvider = "supportedConditions")
    public void parsesSupportedSubset(String xpath, Condition expected) {
        assertEquals(FilterConditionParser.parse(xpath), Optional.of(expected));
    }

    @DataProvider
    @NotNull
    public Object[][] supportedConditions() {
        return new Object[][] {
                { "$ctx:mode = 'a'", new Compare("$ctx:mode", true, "a") },
                { "$trp:X-Mode != \"b\"", new Compare("$trp:X-Mode", false, "b") },
                { "  get-property('mode')  ", new Truthy("get-property('mode')") },
                { "boolean($trp:X-Flag)", new Truthy("$trp:X-Flag") },
                { "true()", new Constant(true) },
                { "not(false())", new Not(new Constant(false)) },
                { "//order[type='x']/priority = 'high'", new Compare("//order[type='x']/priority", true, "high") },
                { "$trp:A = 'on' and ($trp:B = 'on' or not($trp:C = 'on'))",
                        new Binary(new Compare("$trp:A", true, "on"), true,
                                new Binary(new Compare("$trp:B", true, "on"), false,
                                        new Not(new Compare("$trp:C", true, "on")))) },
                { "$ctx:order or $ctx:android", new Binary(new Truthy("$ctx:order"), false,
                        new Truthy("$ctx:android")) },
        };
    }

    @Test(dataProvider = "unsupportedConditions")
    public void rejectsConditionsOutsideTheSubset(String xpath) {
        assertTrue(FilterConditionParser.parse(xpath).isEmpty(), "expected no parse for '" + xpath + "'");
    }

    @DataProvider
    @NotNull
    public Object[][] unsupportedConditions() {
        return new Object[][] {
                { "${payload.age > 18}" },
                { "$trp:X-Count > 5" },
                { "$ctx:count = 5" },
                { "'a' = $ctx:mode" },
                { "$ctx:a = 'x' and" },
                { "not($ctx:a" },
                { "$ctx:a = 'unterminated" },
                { "get-property('a') = 'it''s'" },
                { "$trp:A|$trp:B = 'x'" },
                { "$ctx:a+1 = '2'" },
                { "" },
        };
    }
}
