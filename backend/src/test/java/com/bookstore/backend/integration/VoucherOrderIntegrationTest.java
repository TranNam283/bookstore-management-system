package com.bookstore.backend.integration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bookstore.backend.cache.DataCacheRegistry;
import com.bookstore.backend.entities.Author;
import com.bookstore.backend.entities.Book;
import com.bookstore.backend.entities.Category;
import com.bookstore.backend.entities.Promotion;
import com.bookstore.backend.entities.PromotionProgram;
import com.bookstore.backend.entities.Publisher;
import com.bookstore.backend.entities.User;
import com.bookstore.backend.entities.Voucher;
import com.bookstore.backend.repository.AuthorRepository;
import com.bookstore.backend.repository.BookRepository;
import com.bookstore.backend.repository.CategoryRepository;
import com.bookstore.backend.repository.PromotionProgramRepository;
import com.bookstore.backend.repository.PromotionRepository;
import com.bookstore.backend.repository.PublisherRepository;
import com.bookstore.backend.repository.UserRepository;
import com.bookstore.backend.repository.VoucherRepository;
import com.bookstore.backend.repository.VoucherUsageRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * Đặt hàng có khuyến mãi + voucher rồi hủy đơn, chạy với Spring + database H2 thật (không mock
 * repository): bắt được lỗi kiểu persistence context bị xóa giữa transaction.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@WithMockUser
class VoucherOrderIntegrationTest {

  @Autowired private MockMvc mockMvc;
  @Autowired private ObjectMapper mapper;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private DataCacheRegistry cacheRegistry;

  @Autowired private UserRepository userRepository;
  @Autowired private CategoryRepository categoryRepository;
  @Autowired private AuthorRepository authorRepository;
  @Autowired private PublisherRepository publisherRepository;
  @Autowired private BookRepository bookRepository;
  @Autowired private PromotionProgramRepository programRepository;
  @Autowired private PromotionRepository promotionRepository;
  @Autowired private VoucherRepository voucherRepository;
  @Autowired private VoucherUsageRepository voucherUsageRepository;

  @MockBean private com.bookstore.backend.service.MomoService momoService;

  private User user;
  private Book book;
  private Voucher voucher;

  @BeforeEach
  void setup() {
    user =
        userRepository.save(
            User.builder()
                .email("voucher.customer@example.com")
                .fullname("Khach Voucher")
                .password("pass")
                .role(3)
                .status(1)
                .build());
    Author author =
        authorRepository.save(
            Author.builder()
                .fullname("Tac gia V")
                .slug("tac-gia-v")
                .createdAt(LocalDateTime.now())
                .build());
    Publisher publisher =
        publisherRepository.save(
            Publisher.builder().name("NXB V").slug("nxb-v").createdAt(LocalDateTime.now()).build());
    Category category =
        categoryRepository.save(
            Category.builder()
                .name("The loai V")
                .slug("the-loai-v")
                .status(1)
                .createdAt(LocalDateTime.now())
                .build());
    book =
        bookRepository.save(
            Book.builder()
                .title("Sach Voucher")
                .slug("sach-voucher")
                .description("mo ta")
                .publicationDate(LocalDate.of(2024, 1, 1))
                .numberOfPages(100)
                .weight(0.5)
                .width(10.0)
                .length(20.0)
                .thickness(1.0)
                .status(1)
                .price(200.0)
                .discount(0.0)
                .stock(50)
                .author(author)
                .publisher(publisher)
                .category(category)
                .createdAt(LocalDateTime.now())
                .build());

    // chương trình khuyến mãi đang chạy gồm: giảm 10% mọi sách + voucher V50
    PromotionProgram program =
        programRepository.save(
            PromotionProgram.builder()
                .code("KM-TEST")
                .name("KM test")
                .startAt(LocalDateTime.now().minusDays(1))
                .endAt(LocalDateTime.now().plusDays(1))
                .status(1)
                .createdAt(LocalDateTime.now())
                .build());
    promotionRepository.save(
        Promotion.builder()
            .program(program)
            .discountType("PERCENT")
            .discountValue(10.0)
            .scope("ALL")
            .categories(List.of())
            .books(List.of())
            .build());
    voucher =
        voucherRepository.save(
            Voucher.builder()
                .program(program)
                .code("V50")
                .name("Giam 50")
                .discountType("FIXED")
                .discountValue(50.0)
                .minOrderValue(100.0)
                .usageLimit(5)
                .usedCount(0)
                .perUserLimit(1)
                .build());
    cacheRegistry.invalidateAll();
  }

  private Integer usedCount() {
    return jdbc.queryForObject(
        "select used_count from voucher where id = ?", Integer.class, voucher.getId());
  }

  // 3 x 200 = 600; khuyến mãi 10% = 20/cuốn -> 60; voucher 50 -> tổng 490; hủy đơn -> hoàn lượt
  @Test
  void createOrderWithVoucher_thenCancel_shouldReleaseUsage() throws Exception {
    Map<String, Object> body =
        Map.of(
            "fullname", "Khach Voucher",
            "phone", "0912345678",
            "speaddress", "1 Le Loi",
            "city", "Ha Noi",
            "ward", "Hoan Kiem",
            "paymethod", "cod",
            "voucherCode", "v50",
            "items", List.of(Map.of("bookId", book.getId(), "quantity", 3)));

    String json =
        mockMvc
            .perform(
                post("/api/order/user/" + user.getId())
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(mapper.writeValueAsString(body)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.subtotal").value(600.0))
            .andExpect(jsonPath("$.discountTotal").value(60.0))
            .andExpect(jsonPath("$.voucherCode").value("V50"))
            .andExpect(jsonPath("$.voucherDiscount").value(50.0))
            .andExpect(jsonPath("$.total").value(490.0))
            .andExpect(jsonPath("$.items[0].promotionName").value("KM test"))
            .andReturn()
            .getResponse()
            .getContentAsString();
    String orderId = mapper.readTree(json).get("id").asText();
    assertEquals(1, usedCount());
    assertEquals(1, voucherUsageRepository.count());

    mockMvc.perform(put("/api/order/" + orderId).param("status", "4")).andExpect(status().isOk());

    assertEquals(0, usedCount());
    assertEquals(0, voucherUsageRepository.count());
  }

  // Mỗi khách chỉ được dùng 1 lần
  @Test
  void secondUseBySameCustomer_shouldBeRejected() throws Exception {
    Map<String, Object> body =
        Map.of(
            "fullname", "Khach Voucher",
            "phone", "0912345678",
            "speaddress", "1 Le Loi",
            "city", "Ha Noi",
            "ward", "Hoan Kiem",
            "paymethod", "cod",
            "voucherCode", "V50",
            "items", List.of(Map.of("bookId", book.getId(), "quantity", 1)));
    String payload = mapper.writeValueAsString(body);
    mockMvc
        .perform(
            post("/api/order/user/" + user.getId())
                .contentType(MediaType.APPLICATION_JSON)
                .content(payload))
        .andExpect(status().isOk());
    mockMvc
        .perform(
            post("/api/order/user/" + user.getId())
                .contentType(MediaType.APPLICATION_JSON)
                .content(payload))
        .andExpect(status().isBadRequest());
    assertEquals(1, usedCount());
  }
}
