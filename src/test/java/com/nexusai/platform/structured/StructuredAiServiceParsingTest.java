package com.nexusai.platform.structured;

import com.nexusai.platform.dto.ClassifyResponse;
import com.nexusai.platform.dto.ExtractResponse;
import com.nexusai.platform.dto.SummarizeResponse;
import com.nexusai.platform.resilience.AiResilienceService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class StructuredAiServiceParsingTest {

    @Test
    @DisplayName("SummarizationMode enum has exactly 4 values SHORT, DETAILED, BULLET, EXECUTIVE")
    void summarizationModeEnumValuesPresent() {
        SummarizationMode[] values = SummarizationMode.values();
        assertEquals(4, values.length, "Should have 4 modes");
        assertEquals(SummarizationMode.SHORT, SummarizationMode.valueOf("SHORT"));
        assertEquals(SummarizationMode.DETAILED, SummarizationMode.valueOf("DETAILED"));
        assertEquals(SummarizationMode.BULLET, SummarizationMode.valueOf("BULLET"));
        assertEquals(SummarizationMode.EXECUTIVE, SummarizationMode.valueOf("EXECUTIVE"));
    }

    @Test
    @DisplayName("mapPerson flat-top-level returns Person with name")
    void mapPersonFlatTopLevelName() {
        StructuredAiServiceImpl s = new StructuredAiServiceImpl(null, null, null, new AiResilienceService());
        var testClass = new Object() {
            ExtractResponse.Person callMapPerson(Map<String, Object> raw) throws Exception {
                var m = StructuredAiServiceImpl.class.getDeclaredMethod("mapPerson", Map.class);
                m.setAccessible(true);
                return (ExtractResponse.Person) m.invoke(s, raw);
            }
        };

        Map<String, Object> raw = Map.of("name", "John Smith", "age", 35, "profession", "Software Engineer");
        try {
            ExtractResponse.Person p = testClass.callMapPerson(raw);
            assertNotNull(p);
            assertEquals("John Smith", p.name());
            assertEquals(35, p.age());
            assertEquals("Software Engineer", p.profession());
        } catch (Exception e) {
            fail(e);
        }
    }

    @Test
    @DisplayName("mapClassify maps category/priority/confidence correctly with fallback priority")
    void mapClassifyCorrectWithPriorityFallback() {
        StructuredAiServiceImpl s = new StructuredAiServiceImpl(null, null, null, new AiResilienceService());
        var testClass = new Object() {
            ClassifyResponse callMapClassify(Map<String, Object> raw, long lat) throws Exception {
                var m = StructuredAiServiceImpl.class.getDeclaredMethod("mapClassify", Map.class, long.class);
                m.setAccessible(true);
                return (ClassifyResponse) m.invoke(s, raw, lat);
            }
        };
        Map<String, Object> raw = Map.of(
                "category", "AUTHENTICATION",
                "priority", "HIGH",
                "confidence", "0.92",
                "reasoning", "Request mentions login failure.");
        try {
            ClassifyResponse c = testClass.callMapClassify(raw, 80L);
            assertEquals("AUTHENTICATION", c.category());
            assertEquals(ClassifyResponse.Priority.HIGH, c.priority());
            assertEquals(0.92, c.confidence(), 0.0001);
            assertEquals(80L, c.latencyMs());
            assertEquals("Request mentions login failure.", c.reasoning());
        } catch (Exception e) {
            fail(e);
        }
    }

    @Test
    @DisplayName("mapClassify unknown priority defaults to MEDIUM")
    void mapClassifyUnknownPriorityDefaultsMedium() {
        StructuredAiServiceImpl s = new StructuredAiServiceImpl(null, null, null, new AiResilienceService());
        var testClass = new Object() {
            ClassifyResponse call(Map<String, Object> raw, long lat) throws Exception {
                var m = StructuredAiServiceImpl.class.getDeclaredMethod("mapClassify", Map.class, long.class);
                m.setAccessible(true);
                return (ClassifyResponse) m.invoke(s, raw, lat);
            }
        };
        try {
            ClassifyResponse c = testClass.call(Map.of(
                    "category", "GENERAL",
                    "priority", "BOGUS_VALUE",
                    "confidence", 0.5), 12L);
            assertEquals(ClassifyResponse.Priority.MEDIUM, c.priority());
        } catch (Exception e) {
            fail(e);
        }
    }

    @Test
    @DisplayName("parseBullets handles hyphen, bullet, numbered lists, and plain falls back to whole string")
    void parseBulletsHandlesAllListStyles() {
        StructuredAiServiceImpl s = new StructuredAiServiceImpl(null, null, null, new AiResilienceService());
        var helper = new Object() {
            List<String> call(String content) throws Exception {
                var m = StructuredAiServiceImpl.class.getDeclaredMethod("parseBullets", String.class);
                m.setAccessible(true);
                @SuppressWarnings("unchecked")
                List<String> r = (List<String>) m.invoke(s, content);
                return r;
            }
        };
        try {
            List<String> hyphen = helper.call("- first\n- second\n- third");
            assertEquals(List.of("first", "second", "third"), hyphen);
            List<String> numbered = helper.call("1. alpha\n2. beta\n3. gamma");
            assertEquals(List.of("alpha", "beta", "gamma"), numbered);
            List<String> noPrefix = helper.call("just a plain sentence");
            assertEquals(List.of("just a plain sentence"), noPrefix);
            List<String> blank = helper.call("");
            assertEquals(List.of(""), blank);
        } catch (Exception e) {
            fail(e);
        }
    }

    @Test
    @DisplayName("parseExecutive correctly populates 4 fields from labeled sections")
    void parseExecutivePopulatesFourFields() {
        StructuredAiServiceImpl s = new StructuredAiServiceImpl(null, null, null, new AiResilienceService());
        var helper = new Object() {
            SummarizeResponse.Executive call(String content) throws Exception {
                var m = StructuredAiServiceImpl.class.getDeclaredMethod("parseExecutive", String.class);
                m.setAccessible(true);
                return (SummarizeResponse.Executive) m.invoke(s, content);
            }
        };
        String input = "Context: Quarterly review prep\n" +
                "Key Findings: Revenue grew 18%.\n" +
                "Recommendations: Launch pilot in Q3.\n" +
                "Decision Required: Approve budget for pilot.";
        try {
            SummarizeResponse.Executive exec = helper.call(input);
            assertEquals("Quarterly review prep", exec.context());
            assertEquals("Revenue grew 18%.", exec.keyFindings());
            assertEquals("Launch pilot in Q3.", exec.recommendations());
            assertEquals("Approve budget for pilot.", exec.decisionRequired());
        } catch (Exception e) {
            fail(e);
        }
    }

    @Test
    @DisplayName("parseExecutive blank input returns all empty strings")
    void parseExecutiveBlankInputReturnsEmpty() {
        StructuredAiServiceImpl s = new StructuredAiServiceImpl(null, null, null, new AiResilienceService());
        var helper = new Object() {
            SummarizeResponse.Executive call(String content) throws Exception {
                var m = StructuredAiServiceImpl.class.getDeclaredMethod("parseExecutive", String.class);
                m.setAccessible(true);
                return (SummarizeResponse.Executive) m.invoke(s, content);
            }
        };
        try {
            SummarizeResponse.Executive exec = helper.call("");
            assertEquals("", exec.context());
            assertEquals("", exec.keyFindings());
            assertEquals("", exec.recommendations());
            assertEquals("", exec.decisionRequired());
        } catch (Exception e) {
            fail(e);
        }
    }

    @Test
    @DisplayName("mapCompany from nested map returns name/industry/website")
    void mapCompanyNestedMap() {
        StructuredAiServiceImpl s = new StructuredAiServiceImpl(null, null, null, new AiResilienceService());
        var helper = new Object() {
            ExtractResponse.Company call(Map<String, Object> raw) throws Exception {
                var m = StructuredAiServiceImpl.class.getDeclaredMethod("mapCompany", Map.class);
                m.setAccessible(true);
                return (ExtractResponse.Company) m.invoke(s, raw);
            }
        };
        Map<String, Object> raw = Map.of(
                "company", Map.of(
                        "name", "Acme Corp",
                        "industry", "Manufacturing",
                        "website", "https://acme.example.com"
                )
        );
        try {
            ExtractResponse.Company company = helper.call(raw);
            assertNotNull(company);
            assertEquals("Acme Corp", company.name());
            assertEquals("Manufacturing", company.industry());
            assertEquals("https://acme.example.com", company.website());
        } catch (Exception e) {
            fail(e);
        }
    }

    @Test
    @DisplayName("mapCompany absent returns null")
    void mapCompanyAbsentReturnsNull() {
        StructuredAiServiceImpl s = new StructuredAiServiceImpl(null, null, null, new AiResilienceService());
        var helper = new Object() {
            ExtractResponse.Company call(Map<String, Object> raw) throws Exception {
                var m = StructuredAiServiceImpl.class.getDeclaredMethod("mapCompany", Map.class);
                m.setAccessible(true);
                return (ExtractResponse.Company) m.invoke(s, raw);
            }
        };
        try {
            assertNull(helper.call(Map.of("name", "John")));
        } catch (Exception e) {
            fail(e);
        }
    }
}
