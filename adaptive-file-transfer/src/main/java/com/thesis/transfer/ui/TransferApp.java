package com.thesis.transfer.ui;

import com.thesis.transfer.application.ApplicationContext;
import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.image.Image;
import javafx.stage.Stage;
import org.slf4j.LoggerFactory;

public class TransferApp extends Application {

    private ApplicationContext context;

    @Override
    public void start(Stage stage) {
        try {
            context = new ApplicationContext();
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/fxml/main.fxml"));
            loader.setControllerFactory(type -> new MainController(context));
            Parent root = loader.load();
            Scene scene = new Scene(root, 1080, 760);
            scene.getStylesheets().add(getClass().getResource("/css/app.css").toExternalForm());
            
        // Application window icon
        stage.getIcons().add(
                new Image(getClass().getResourceAsStream(
                        "/assets/img/logo_icon.png"
                ))
        );
            stage.setTitle("RFT_v0.2");
            stage.setMinWidth(900);
            stage.setMinHeight(640);
            stage.setScene(scene);
            stage.show();
        } catch (Exception e) {
            LoggerFactory.getLogger(TransferApp.class).error("Startup failed", e);
            new Alert(Alert.AlertType.ERROR, "The application could not start:\n" + e.getMessage(), ButtonType.CLOSE)
                    .showAndWait();
            javafx.application.Platform.exit();
        }
    }

    @Override
    public void stop() throws Exception {
        if (context != null) context.close();
    }
}
