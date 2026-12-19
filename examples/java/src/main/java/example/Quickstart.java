package example;

import com.avatcado.testing.AvatcadoMock;

public final class Quickstart {
    public static void main(String[] args) {
        var mock = new AvatcadoMock().vat("DE111111111").valid();
        var client = mock.client();
        var result = client.vat().validate("DE111111111");
        System.out.println(result.data().valid());
        mock.verify();
    }
}
