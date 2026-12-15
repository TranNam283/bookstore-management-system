package com.bookstore.backend.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bookstore.backend.cache.DataCacheRegistry;
import com.bookstore.backend.entities.Author;
import com.bookstore.backend.entities.Book;
import com.bookstore.backend.entities.Category;
import com.bookstore.backend.entities.Publisher;
import com.bookstore.backend.entities.User;
import com.bookstore.backend.repository.AuthorRepository;
import com.bookstore.backend.repository.BookRepository;
import com.bookstore.backend.repository.CategoryRepository;
import com.bookstore.backend.repository.PublisherRepository;
import com.bookstore.backend.repository.UserRepository;
import com.bookstore.backend.utils.JwtUtils;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

/**
 * Quy trình đơn hàng chạy thật qua API + database H2 (MoMo ở chế độ giả lập, ĐVVC giả lập ký
 * webhook): đặt hàng -> xác nhận -> tạo vận đơn -> ĐVVC lấy hàng / giao -> trả hàng; khách tự hủy;
 * thanh toán MoMo.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@WithMockUser
class OrderFlowIntegrationTest {

  @Autowired private MockMvc mockMvc;
  @Autowired private ObjectMapper mapper;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private EntityManager entityManager;
  @Autowired private JwtUtils jwtUtils;
  @Autowired private DataCacheRegistry cacheRegistry;

  @Autowired private UserRepository userRepository;
  @Autowired private CategoryRepository categoryRepository;
  @Autowired private AuthorRepository authorRepository;
  @Autowired private PublisherRepository publisherRepository;
  @Autowired private BookRepository bookRepository;

  private User customer;
  private User staff;
  private Book book;

  @BeforeEach
  void setup() {
    customer =
        userRepository.save(
            User.builder()
                .email("flow.customer@example.com")
                .fullname("Khach Quy Trinh")
                .password("pass")
                .role(3)
                .status(1)
                .build());
    staff =
        userRepository.save(
            User.builder()
                .email("flow.staff@example.com")
                .fullname("Nhan Vien Ban Hang")
                .password("pass")
                .role(1)
                .status(1)
                .build());
    Author author =
        authorRepository.save(
            Author.builder()
                .fullname("Tac gia F")
                .slug("tac-gia-f")
                .createdAt(LocalDateTime.now())
                .build());
    Publisher publisher =
        publisherRepository.save(
            Publisher.builder().name("NXB F").slug("nxb-f").createdAt(LocalDateTime.now()).build());
    Category category =
        categoryRepository.save(
            Category.builder()
                .name("The loai F")
                .slug("the-loai-f")
                .status(1)
                .createdAt(LocalDateTime.now())
                .build());
    book =
        bookRepository.save(
            Book.builder()
                .title("Sach Quy Trinh")
                .slug("sach-quy-trinh")
                .description("mo ta")
                .publicationDate(LocalDate.of(2024, 1, 1))
                .numberOfPages(100)
                .weight(0.5)
                .width(10.0)
                .length(20.0)
                .thickness(1.0)
                .status(1)
                .price(100_000.0)
                .discount(0.0)
                .stock(10)
                .author(author)
                .publisher(publisher)
                .category(category)
                .createdAt(LocalDateTime.now())
                .build());
    cacheRegistry.invalidateAll();
  }

  // ------------------------------------------------------------------ helpers

  private String bearer(User user) {
    return "Bearer " + jwtUtils.generateToken(user);
  }

  private JsonNode json(ResultActions actions) throws Exception {
    return mapper.readTree(actions.andReturn().getResponse().getContentAsString());
  }

  private JsonNode placeOrder(String paymethod, int quantity) throws Exception {
    Map<String, Object> body =
        Map.of(
            "fullname", "Khach Quy Trinh",
            "phone", "0912345678",
            "speaddress", "1 Le Loi",
            "city", "Ha Noi",
            "ward", "Hoan Kiem",
            "paymethod", paymethod,
            "items", List.of(Map.of("bookId", book.getId(), "quantity", quantity)));
    return json(
        mockMvc
            .perform(
                post("/api/order/user/" + customer.getId())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(mapper.writeValueAsString(body)))
            .andExpect(status().isOk()));
  }

  private ResultActions staffSetsStatus(String orderId, int status) throws Exception {
    return mockMvc.perform(
        put("/api/order/" + orderId)
            .param("status", String.valueOf(status))
            .header("Authorization", bearer(staff)));
  }

  private String createShipment(String orderId) throws Exception {
    return json(mockMvc
            .perform(post("/api/shipping/orders/" + orderId).header("Authorization", bearer(staff)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value(1))
            .andExpect(jsonPath("$.shipment.status").value("READY_TO_PICK")))
        .at("/shipment/trackingCode")
        .asText();
  }

  private ResultActions carrierReports(String trackingCode, String status, String note)
      throws Exception {
    return mockMvc.perform(
        post("/api/carrier-sim/shipments/" + trackingCode + "/events")
            .contentType(MediaType.APPLICATION_JSON)
            .content(
                mapper.writeValueAsString(
                    note == null
                        ? Map.of("status", status, "location", "Buu cuc Ha Noi")
                        : Map.of("status", status, "location", "Buu cuc Ha Noi", "note", note))));
  }

  // JPA ghi xuống DB khi flush: đẩy các thay đổi trong transaction xuống H2 trước khi đếm bằng SQL
  private int stock() {
    entityManager.flush();
    return jdbc.queryForObject("select stock from book where id = ?", Integer.class, book.getId());
  }

  private int payments(String orderId, int status) {
    entityManager.flush();
    return jdbc.queryForObject(
        "select count(*) from payment where order_id = ? and status = ?",
        Integer.class,
        orderId,
        status);
  }

  // ------------------------------------------------------------------ tests

  // COD: đặt -> xác nhận -> tạo vận đơn -> ĐVVC lấy hàng -> giao thành công -> trả hàng
  @Test
  void codOrder_fullLifecycle() throws Exception {
    JsonNode order = placeOrder("cod", 2);
    String id = order.get("id").asText();
    String code = order.get("orderCode").asText();
    assertEquals(0, order.get("status").asInt());
    assertEquals(8, stock());

    staffSetsStatus(id, 1)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value(1))
        .andExpect(jsonPath("$.staffName").value("Nhan Vien Ban Hang"));

    // nhân viên không tự chuyển "Đang giao"
    staffSetsStatus(id, 2)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.message").value(Matchers.containsString("đơn vị vận chuyển")));

    String tracking = createShipment(id);

    carrierReports(tracking, "PICKED_UP", null)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("PICKED_UP"))
        .andExpect(jsonPath("$.orderStatus").value(2));
    mockMvc
        .perform(get("/api/order/" + id))
        .andExpect(jsonPath("$.status").value(2))
        .andExpect(jsonPath("$.exportReceiptCode").isNotEmpty());

    carrierReports(tracking, "DELIVERED", null).andExpect(status().isOk());
    mockMvc
        .perform(get("/api/order/" + id))
        .andExpect(jsonPath("$.status").value(3))
        .andExpect(jsonPath("$.deliveredAt").isNotEmpty())
        .andExpect(jsonPath("$.shipment.events.length()").value(3));
    assertEquals(1, payments(id, 1)); // ĐVVC đã thu hộ COD

    // khách yêu cầu trả hàng -> nhân viên duyệt -> hoàn kho + hoàn tiền
    mockMvc
        .perform(
            post("/api/order/user/" + customer.getId() + "/" + code + "/return")
                .header("Authorization", bearer(customer))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"Sach bi loi in\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value(3))
        .andExpect(jsonPath("$.returnStatus").value("REQUESTED"));

    mockMvc
        .perform(
            post("/api/order/" + id + "/return/approve").header("Authorization", bearer(staff)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value(5))
        .andExpect(jsonPath("$.returnStatus").value("APPROVED"));
    assertEquals(10, stock());
    assertEquals(1, payments(id, 0));
  }

  // Khách tự hủy khi đơn còn chờ xác nhận; tài khoản khác không hủy được; đã xác nhận thì không hủy
  @Test
  void customerCancel_rules() throws Exception {
    JsonNode first = placeOrder("cod", 3);
    String firstCode = first.get("orderCode").asText();
    assertEquals(7, stock());

    User other =
        userRepository.save(
            User.builder()
                .email("other@example.com")
                .fullname("Nguoi Khac")
                .password("pass")
                .role(3)
                .status(1)
                .build());
    mockMvc
        .perform(
            post("/api/order/user/" + customer.getId() + "/" + firstCode + "/cancel")
                .header("Authorization", bearer(other))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"Doi y\"}"))
        .andExpect(status().isForbidden());

    mockMvc
        .perform(
            post("/api/order/user/" + customer.getId() + "/" + firstCode + "/cancel")
                .header("Authorization", bearer(customer))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"Doi y, khong mua nua\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value(4))
        .andExpect(jsonPath("$.cancelledBy").value("CUSTOMER"))
        .andExpect(jsonPath("$.cancelReason").value("Doi y, khong mua nua"));
    assertEquals(10, stock());

    JsonNode second = placeOrder("cod", 1);
    staffSetsStatus(second.get("id").asText(), 1).andExpect(status().isOk());
    mockMvc
        .perform(
            post("/api/order/user/"
                    + customer.getId()
                    + "/"
                    + second.get("orderCode").asText()
                    + "/cancel")
                .header("Authorization", bearer(customer))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"Doi y\"}"))
        .andExpect(status().isConflict());
  }

  // MoMo (giả lập): hủy giao dịch -> vẫn chờ thanh toán; thanh toán lại -> Chờ xác nhận, trừ kho
  @Test
  void momoOrder_simulatorPayment() throws Exception {
    JsonNode order = placeOrder("momo", 2);
    String id = order.get("id").asText();
    String code = order.get("orderCode").asText();
    assertEquals(-1, order.get("status").asInt());
    assertNotNull(order.get("paymentExpiresAt").asText());
    assertEquals(10, stock()); // MoMo chưa thanh toán thì chưa trừ kho

    mockMvc
        .perform(post("/api/payment/momo/qr/" + code))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.payUrl").value(Matchers.containsString("/payment/momo-simulator")));

    mockMvc
        .perform(
            post("/api/payment/momo/simulator/" + code)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"result\":\"cancel\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.outcome").value("FAILED"));
    mockMvc.perform(get("/api/order/" + id)).andExpect(jsonPath("$.status").value(-1));

    mockMvc
        .perform(
            post("/api/payment/momo/simulator/" + code)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"result\":\"success\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.outcome").value("PAID"))
        .andExpect(jsonPath("$.redirectUrl").value(Matchers.containsString("result=successful")));
    mockMvc.perform(get("/api/order/" + id)).andExpect(jsonPath("$.status").value(0));
    assertEquals(8, stock());
    assertEquals(1, payments(id, 1));

    // đã thanh toán rồi thì không tạo yêu cầu thanh toán nữa
    mockMvc.perform(post("/api/payment/momo/qr/" + code)).andExpect(status().isConflict());
  }

  // Giao thất bại: hàng hoàn về kho, đơn COD chưa thu được tiền nên không có giao dịch
  @Test
  void failedDelivery_shouldReturnStock() throws Exception {
    JsonNode order = placeOrder("cod", 4);
    String id = order.get("id").asText();
    staffSetsStatus(id, 1).andExpect(status().isOk());
    String tracking = createShipment(id);
    carrierReports(tracking, "PICKED_UP", null).andExpect(status().isOk());
    assertEquals(6, stock());

    carrierReports(tracking, "FAILED", "Khach khong nghe may")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.orderStatus").value(6));
    assertEquals(10, stock());
    assertEquals(0, payments(id, 1));
  }

  // Webhook không có chữ ký đúng -> 400, đơn không đổi
  @Test
  void webhook_withoutValidSignature_shouldBeRejected() throws Exception {
    JsonNode order = placeOrder("cod", 1);
    String id = order.get("id").asText();
    staffSetsStatus(id, 1).andExpect(status().isOk());
    String tracking = createShipment(id);

    mockMvc
        .perform(
            post("/api/shipping/webhook")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"trackingCode\":\""
                        + tracking
                        + "\",\"status\":\"PICKED_UP\",\"signature\":\"forged\"}"))
        .andExpect(status().isBadRequest());
    mockMvc.perform(get("/api/order/" + id)).andExpect(jsonPath("$.status").value(1));
  }
}
