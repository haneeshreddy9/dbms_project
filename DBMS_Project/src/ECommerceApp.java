package src; 

import java.sql.*;
import java.util.Scanner;

public class ECommerceApp {
    static final String DB_URL = "jdbc:mysql://localhost:3306/ecommerce_db";
    static final String USER = "haneesh"; 
    static final String PASS = "ap09cl8998"; 

    private static final Scanner sc = new Scanner(System.in);
    private static final int CURRENT_USER_ID = 1; 

    private static Connection getConnection() throws SQLException {
        return DriverManager.getConnection(DB_URL, USER, PASS);
    }

    public static void main(String[] args) {
        while (true) {
            System.out.println("\n--- E-COMMERCE SYSTEM MENU ---");
            System.out.println("1. View Available Products");
            System.out.println("2. Add Product to Cart");
            System.out.println("3. Checkout (Generate Bill)");
            System.out.println("4. View Wallet Balance");
            System.out.println("5. Exit");
            System.out.print("Enter choice: ");
            
            int choice = sc.nextInt();
            switch (choice) {
                case 1:
                    viewProducts();
                    break;
                case 2:
                    addToCart();
                    break;
                case 3:
                    checkout();
                    break;
                case 4:
                    viewWalletBalance();
                    break;
                case 5:
                    System.out.println("Cleaning up cart and restoring inventory...");
                    restoreCartInventory();
                    System.out.println("Exiting system. Goodbye!");
                    System.exit(0);
                default:
                    System.out.println("Invalid choice. Try again.");
            }
        }
    }

    private static void viewProducts() {
        String sql = "SELECT * FROM products";
        try (Connection conn = getConnection();
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery(sql)) {

            System.out.println("\nID | Product Name | Price | Stock");
            System.out.println("----------------------------------");
            while (rs.next()) {
                System.out.printf("%d | %-12s | $%.2f | %d\n", 
                    rs.getInt("product_id"), rs.getString("product_name"), 
                    rs.getDouble("price"), rs.getInt("stock_count"));
            }
        } catch (SQLException e) {
            System.out.println("Error fetching products: " + e.getMessage());
        }
    }

    private static void addToCart() {
        System.out.print("Enter Product ID to add: ");
        int pid = sc.nextInt();
        System.out.print("Enter Quantity: ");
        int qty = sc.nextInt();

        try (Connection conn = getConnection()) {
            String checkSql = "SELECT stock_count FROM products WHERE product_id = ?";
            PreparedStatement pstmt = conn.prepareStatement(checkSql);
            pstmt.setInt(1, pid);
            ResultSet rs = pstmt.executeQuery();

            if (rs.next()) {
                int stock = rs.getInt("stock_count");
                if (stock >= qty) {
                    String updateStock = "UPDATE products SET stock_count = stock_count - ? WHERE product_id = ?";
                    PreparedStatement pstmt2 = conn.prepareStatement(updateStock);
                    pstmt2.setInt(1, qty);
                    pstmt2.setInt(2, pid);
                    pstmt2.executeUpdate();

                    String addToCart = "INSERT INTO cart_items (cart_id, product_id, quantity) VALUES ((SELECT cart_id FROM cart WHERE user_id = ?), ?, ?)";
                    PreparedStatement pstmt3 = conn.prepareStatement(addToCart);
                    pstmt3.setInt(1, CURRENT_USER_ID);
                    pstmt3.setInt(2, pid);
                    pstmt3.setInt(3, qty);
                    pstmt3.executeUpdate();

                    System.out.println("Success: Product added to cart and inventory updated.");
                } else {
                    System.out.println("Validation Error: Insufficient stock!");
                }
            } else {
                System.out.println("Validation Error: Product ID not found.");
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    private static void checkout() {
        try (Connection conn = getConnection()) {
            conn.setAutoCommit(false); 

            String totalSql = "SELECT SUM(p.price * ci.quantity) as total FROM cart_items ci JOIN products p ON ci.product_id = p.product_id WHERE ci.cart_id = (SELECT cart_id FROM cart WHERE user_id = ?)";
            PreparedStatement pstmt = conn.prepareStatement(totalSql);
            pstmt.setInt(1, CURRENT_USER_ID);
            ResultSet rs = pstmt.executeQuery();
            
            double total = 0;
            if (rs.next()) total = rs.getDouble("total");

            if (total <= 0) {
                System.out.println("Validation Error: Your cart is empty!");
                return;
            }

            PreparedStatement pstmtW = conn.prepareStatement("SELECT wallet_balance FROM users WHERE user_id = ?");
            pstmtW.setInt(1, CURRENT_USER_ID);
            ResultSet rsW = pstmtW.executeQuery();
            rsW.next();
            double balance = rsW.getDouble("wallet_balance");

            if (balance < total) {
                System.out.println("Validation Error: Insufficient wallet balance!");
                conn.rollback();
                return;
            }

            PreparedStatement pstmtD = conn.prepareStatement("UPDATE users SET wallet_balance = wallet_balance - ? WHERE user_id = ?");
            pstmtD.setDouble(1, total);
            pstmtD.setInt(2, CURRENT_USER_ID);
            pstmtD.executeUpdate();

            PreparedStatement pstmtB = conn.prepareStatement("INSERT INTO bills (user_id, total_amount) VALUES (?, ?)", Statement.RETURN_GENERATED_KEYS);
            pstmtB.setInt(1, CURRENT_USER_ID);
            pstmtB.setDouble(2, total);
            pstmtB.executeUpdate();
            
            ResultSet keys = pstmtB.getGeneratedKeys();
            keys.next();
            int billId = keys.getInt(1);

            PreparedStatement pstmtC = conn.prepareStatement("DELETE FROM cart_items WHERE cart_id = (SELECT cart_id FROM cart WHERE user_id = ?)");
            pstmtC.setInt(1, CURRENT_USER_ID);
            pstmtC.executeUpdate();

            conn.commit(); 
            System.out.println("\n--- FINAL BILL ---");
            System.out.println("Bill ID: " + billId);
            System.out.println("Total Amount Deducted: $" + total);
            System.out.println("Remaining Balance: $" + (balance - total));
            System.out.println("-------------------");

        } catch (SQLException e) {
            System.out.println("Checkout failed: " + e.getMessage());
        }
    }

    private static void viewWalletBalance() {
        try (Connection conn = getConnection()) {
            String sql = "SELECT wallet_balance FROM users WHERE user_id = ?";
            PreparedStatement pstmt = conn.prepareStatement(sql);
            pstmt.setInt(1, CURRENT_USER_ID);
            ResultSet rs = pstmt.executeQuery();
            
            if (rs.next()) {
                double currentBalance = rs.getDouble("wallet_balance");
                System.out.printf("\n💰 Current Wallet Balance: $%.2f\n", currentBalance);
            }
        } catch (SQLException e) {
            System.out.println("Error fetching balance: " + e.getMessage());
        }
    }

    private static void restoreCartInventory() {
        try (Connection conn = getConnection()) {
            String restoreSql = "UPDATE products p JOIN cart_items ci ON p.product_id = ci.product_id SET p.stock_count = p.stock_count + ci.quantity WHERE ci.cart_id = (SELECT cart_id FROM cart WHERE user_id = ?)";
            PreparedStatement pstmt = conn.prepareStatement(restoreSql);
            pstmt.setInt(1, CURRENT_USER_ID);
            pstmt.executeUpdate();

            String clearCart = "DELETE FROM cart_items WHERE cart_id = (SELECT cart_id FROM cart WHERE user_id = ?)";
            PreparedStatement pstmtC = conn.prepareStatement(clearCart);
            pstmtC.setInt(1, CURRENT_USER_ID);
            pstmtC.executeUpdate();
        } catch (SQLException e) {
            System.out.println("Error restoring inventory: " + e.getMessage());
        }
    }
}