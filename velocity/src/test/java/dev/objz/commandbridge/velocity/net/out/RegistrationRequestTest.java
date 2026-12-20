package dev.objz.commandbridge.velocity.net.out;

import dev.objz.commandbridge.net.Endpoint;
import dev.objz.commandbridge.net.ResponseAwaiter;
import dev.objz.commandbridge.net.SendOperation;
import dev.objz.commandbridge.net.payloads.feedback.Feedback;
import dev.objz.commandbridge.net.proto.Envelope;
import dev.objz.commandbridge.net.proto.MessageType;
import dev.objz.commandbridge.scripting.model.Script;
import dev.objz.commandbridge.velocity.TestFixtures;
import dev.objz.commandbridge.velocity.net.out.ctx.RegistrationRequestContext;
import dev.objz.commandbridge.velocity.net.session.ClientSession;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Tests registration feedback classification, including empty command synchronization. */
final class RegistrationRequestTest {

    @BeforeAll
    static void setup() {
        TestFixtures.ensureLog();
    }

    @Test
    void emptySynchronizationSucceeds() {
        assertResult(0, Feedback.empty(), true);
    }

    @Test
    void allCommandsRegisteredSucceeds() {
        assertResult(2, new Feedback(2, 2, 0, List.of(), List.of()), true);
    }

    @Test
    void partialRegistrationFails() {
        assertResult(2, new Feedback(2, 1, 1, List.of(), List.of("registration failed")), false);
    }

    @Test
    void emptyFeedbackCannotSucceedForNonemptyRequest() {
        assertResult(1, Feedback.empty(), false);
    }

    @Test
    void errorsPreventSuccessEvenWithoutFailedCommands() {
        assertResult(1, new Feedback(1, 1, 0, List.of(), List.of("malformed request")), false);
    }

    private void assertResult(int commandCount, Feedback feedback, boolean expected) {
        ResponseAwaiter awaiter = new ResponseAwaiter();
        Endpoint endpoint = new Endpoint() {
            @Override
            public CompletableFuture<Void> send(Envelope request) {
                awaiter.signal(new Envelope(1, request.id(), MessageType.REGISTER_COMMANDS_RESULT,
                        request.to(), request.from(), 0L, Envelope.MAPPER.valueToTree(feedback)));
                return CompletableFuture.completedFuture(null);
            }

            @Override
            public boolean isOpen() {
                return true;
            }
        };
        RegistrationRequest handler = new RegistrationRequest();
        handler.setServerId("proxy-1");
        handler.setEndpointSendFactory((ep, env) -> new SendOperation(ep, env, awaiter));
        Set<Script> scripts = IntStream.range(0, commandCount)
                .mapToObj(i -> new Script(4, "command-" + i, true, null, List.of(), null,
                        List.of(), null, List.of(), List.of()))
                .collect(Collectors.toSet());
        List<Boolean> results = new ArrayList<>();

        handler.accept(new RegistrationRequestContext(new ClientSession(endpoint, "lobby"), scripts,
                Duration.ofSeconds(1), results::add));

        assertEquals(List.of(expected), results);
    }
}
