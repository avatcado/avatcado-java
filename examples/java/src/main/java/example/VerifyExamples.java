package example;

import com.avatcado.*;
import com.avatcado.testing.AvatcadoMock;
import java.util.*;

public final class VerifyExamples {
    public static void main(String[] args) throws Exception {
        for (String type : List.of("org.springframework.context.ApplicationContext", "kotlin.Unit", "scala.Option")) {
            try {
                Class.forName(type);
                throw new AssertionError("Unexpected framework or language runtime");
            } catch (ClassNotFoundException expected) { }
        }
        var mock = new AvatcadoMock();
        mock.vat("DE111111111").valid().vat("DE000000000").invalid()
            .vat("DE123").malformed().vat("DE999999999").unavailable();
        var checkout = new Checkout(mock.client());
        require(checkout.check("DE111111111") == Checkout.Decision.SIMULATED_REGISTERED);
        require(checkout.check("DE000000000") == Checkout.Decision.SIMULATED_UNREGISTERED);
        require(checkout.check("DE123") == Checkout.Decision.CORRECT_FORMAT);
        require(checkout.check("DE999999999") == Checkout.Decision.RETRY_LATER);
        mock.verify();
        var invalid = new AvatcadoMock().vat("DE123").malformed().client();
        var async = invalid.vat().validateAsync("DE123");
        try {
            async.join();
            throw new AssertionError("Expected malformed input");
        } catch (java.util.concurrent.CompletionException failure) {
            require(failure.getCause() instanceof InvalidRequestException);
        }
        Receiver.verifyExample();
        Quickstart.main(args);
        Checkout.main(args);
        System.out.println("Java examples passed");
    }

    private static void require(boolean passed) {
        if (!passed) throw new AssertionError("Unexpected example result");
    }
}
