package edu.college.advisor;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.college.advisor.llm.LlmClient;
import edu.college.advisor.llm.LlmClient.LlmReply;
import edu.college.advisor.service.AgentMemoryService;
import edu.college.advisor.service.ChatHistoryService;
import edu.college.advisor.service.TimeLimits;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** REST API and security: login, JWT, and that the student ID comes only from the token. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ChatApiTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;
    @Autowired ChatHistoryService history;
    @MockitoBean LlmClient llm;
    @Autowired AgentMemoryService memory;

    @BeforeEach
    void setUp() {
        history.clear("22CS101");
        history.clear("22CS114");
        when(llm.modelName()).thenReturn("mock");
        when(llm.chat(anyList(), anyList())).thenReturn(new LlmReply("Hello from the agent.", null, List.of(), 10));
    }

    private String token(String user) throws Exception {
        String body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + user + "\",\"password\":\"demo123\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode json = mapper.readTree(body);
        return json.get("token").asText();
    }

    @Test
    void chatNeedsALogin() throws Exception {
        mvc.perform(post("/api/chat").contentType(MediaType.APPLICATION_JSON).content("{\"message\":\"hi\"}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/chat/history")).andExpect(status().isUnauthorized());
    }

    @Test
    void wrongPasswordIsRejected() throws Exception {
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"arun\",\"password\":\"nope\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void loginReturnsTheStudentProfile() throws Exception {
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"arun\",\"password\":\"demo123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.studentId").value("22CS101"))
                .andExpect(jsonPath("$.name").value("Arun Kumar"))
                .andExpect(jsonPath("$.role").value("STUDENT"));
    }

    @Test
    void studentIdInTheRequestBodyIsIgnored() throws Exception {
        String arun = token("arun");
        mvc.perform(post("/api/chat").header("Authorization", "Bearer " + arun)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"hi\",\"studentId\":\"22CS114\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value("Hello from the agent."));
        // Saved under Arun (from the token), not under Divya (from the body)
        mvc.perform(get("/api/chat/history").header("Authorization", "Bearer " + arun))
                .andExpect(jsonPath("$.length()").value(2));
        mvc.perform(get("/api/chat/history").header("Authorization", "Bearer " + token("divya")))
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void emptyQuestionIsRejected() throws Exception {
        mvc.perform(post("/api/chat").header("Authorization", "Bearer " + token("arun"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"message\":\"  \"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void forgedTokenIsRejected() throws Exception {
        String forged = token("arun").substring(0, 20) + "x" + token("arun").substring(21);
        mvc.perform(get("/api/chat/history").header("Authorization", "Bearer " + forged))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void clearChatAlsoClearsTheSavedPlanAndTimeLimits() throws Exception {
        String arun = token("arun");
        mvc.perform(post("/api/chat").header("Authorization", "Bearer " + arun)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"I cannot come for classes after 1 PM\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.timeLimits").value("classes must end by 1 PM"));
        assertThat(memory.get("22CS101").limits().latestEndHour()).isEqualTo(13);

        mvc.perform(delete("/api/chat/history").header("Authorization", "Bearer " + arun)).andExpect(status().isOk());
        assertThat(memory.get("22CS101").limits()).isEqualTo(TimeLimits.NONE);
    }
}
