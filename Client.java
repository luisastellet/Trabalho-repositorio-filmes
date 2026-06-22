/* ------------------
   Client
  usage: java Client [Server hostname] [Server RTSP listening port] [Video file requested optional]
   ---------------------- */

import java.io.*;
import java.net.*;
import java.util.*;
import java.awt.*;
import java.awt.event.*;
import javax.swing.*;
import javax.swing.Timer;

public class Client {

  JFrame f = new JFrame("Client");
  JButton setupButton = new JButton("Setup");
  JButton playButton = new JButton("Play");
  JButton pauseButton = new JButton("Pause");
  JButton tearButton = new JButton("Teardown");
  JPanel mainPanel = new JPanel();
  JPanel buttonPanel = new JPanel();
  JLabel iconLabel = new JLabel();
  ImageIcon icon;

  // RTP variables:
  // ----------------
  DatagramPacket rcvdp;
  DatagramSocket RTPsocket;
  static int RTP_RCV_PORT = 25000;

  Timer timer;
  byte[] buf;

  final static int INIT = 0;
  final static int READY = 1;
  final static int PLAYING = 2;
  static int state;
  Socket RTSPsocket;
  static BufferedReader RTSPBufferedReader;
  static BufferedWriter RTSPBufferedWriter;
  static String VideoFileName;
  static String ServerHost;
  static int RTSP_server_port;
  int RTSPSeqNb = 0;
  int RTSPid = 0;

  final static String CRLF = "\r\n";
  static int MJPEG_TYPE = 26;

  public Client() {

    f.addWindowListener(new WindowAdapter() {
      public void windowClosing(WindowEvent e) {
        System.exit(0);
      }
    });

    buttonPanel.setLayout(new GridLayout(1, 0));
    buttonPanel.add(setupButton);
    buttonPanel.add(playButton);
    buttonPanel.add(pauseButton);
    buttonPanel.add(tearButton);
    setupButton.addActionListener(new setupButtonListener());
    playButton.addActionListener(new playButtonListener());
    pauseButton.addActionListener(new pauseButtonListener());
    tearButton.addActionListener(new tearButtonListener());

    iconLabel.setIcon(null);

    mainPanel.setLayout(null);
    mainPanel.add(iconLabel);
    mainPanel.add(buttonPanel);
    iconLabel.setBounds(0, 0, 380, 280);
    buttonPanel.setBounds(0, 280, 380, 50);

    f.getContentPane().add(mainPanel, BorderLayout.CENTER);
    f.setSize(new Dimension(390, 370));
    f.setVisible(true);

    timer = new Timer(20, new timerListener());
    timer.setInitialDelay(0);
    timer.setCoalesce(true);

    buf = new byte[15000];
  }

  public static void main(String argv[]) throws Exception {
    if (argv.length < 2) {
      System.out
          .println("Usage: java Client [Server hostname] [Server RTSP listening port] [Video file requested optional]");
      System.exit(1);
    }

    RTSP_server_port = Integer.parseInt(argv[1]);
    ServerHost = argv[0];
    InetAddress ServerIPAddr = InetAddress.getByName(ServerHost);

    VideoFileName = selectVideoFromCatalog(argv);

    Socket connectionSocket;
    try {
      connectionSocket = new Socket(ServerIPAddr, RTSP_server_port);
    } catch (IOException ioe) {
      System.out.println("Nao foi possivel conectar ao servidor RTSP em " + ServerHost + ":" + RTSP_server_port);
      System.out.println("Verifique se o Server esta em execucao antes de abrir o Client.");
      return;
    }

    Client theClient = new Client();
    theClient.RTSPsocket = connectionSocket;

    RTSPBufferedReader = new BufferedReader(new InputStreamReader(theClient.RTSPsocket.getInputStream()));
    RTSPBufferedWriter = new BufferedWriter(new OutputStreamWriter(theClient.RTSPsocket.getOutputStream()));

    state = INIT;
  }

  private static String selectVideoFromCatalog(String argv[]) throws Exception {
    if (argv != null && argv.length >= 3 && argv[2] != null && !argv[2].trim().isEmpty()) {
      return argv[2];
    }

    File currentDir = new File(".");
    File[] movieFiles = currentDir.listFiles(new FilenameFilter() {
      public boolean accept(File dir, String name) {
        return name.toLowerCase(Locale.ROOT).endsWith(".mjpeg");
      }
    });

    if (movieFiles == null || movieFiles.length == 0) {
      throw new Exception("Nenhum arquivo .mjpeg foi encontrado no diretorio do cliente.");
    }

    Arrays.sort(movieFiles, new Comparator<File>() {
      public int compare(File a, File b) {
        return String.CASE_INSENSITIVE_ORDER.compare(a.getName(), b.getName());
      }
    });

    String[] options = new String[movieFiles.length];
    for (int i = 0; i < movieFiles.length; i++) {
      options[i] = movieFiles[i].getName();
    }

    String selected = null;
    try {
      selected = (String) JOptionPane.showInputDialog(
          null,
          "Escolha um filme para reproduzir:",
          "Catalogo de Filmes",
          JOptionPane.QUESTION_MESSAGE,
          null,
          options,
          options[0]);
    } catch (HeadlessException ignored) {
    }

    if (selected == null || selected.trim().isEmpty()) {
      Scanner scanner = new Scanner(System.in);
      System.out.println("Catalogo de filmes disponiveis:");
      for (int i = 0; i < options.length; i++) {
        System.out.println((i + 1) + " - " + options[i]);
      }
      System.out.print("Digite o numero do filme: ");
      int choice = scanner.nextInt();

      if (choice < 1 || choice > options.length) {
        throw new Exception("Opcao de filme invalida.");
      }
      selected = options[choice - 1];
    }

    System.out.println("Filme selecionado: " + selected);
    return selected;
  }

  class setupButtonListener implements ActionListener {
    public void actionPerformed(ActionEvent e) {

      if (state == INIT) {
        try {
          RTPsocket = new DatagramSocket(RTP_RCV_PORT);
          RTPsocket.setSoTimeout(5);

        } catch (SocketException se) {
          System.out.println("Socket exception: " + se);
          System.exit(0);
        }

        RTSPSeqNb = 1;
        send_RTSP_request("SETUP");
        if (parse_server_response() != 200)
          System.out.println("Invalid Server Response");
        else {
          state = READY;
          System.out.println("New RTSP state: READY");
        }
      }
    }
  }

  class playButtonListener implements ActionListener {
    public void actionPerformed(ActionEvent e) {

      if (state == READY) {
        RTSPSeqNb++;
        send_RTSP_request("PLAY");
        if (parse_server_response() != 200)
          System.out.println("Invalid Server Response");
        else {
          state = PLAYING;
          System.out.println("New RTSP state: PLAYING");
          timer.start();
        }
      }
    }
  }

  class pauseButtonListener implements ActionListener {
    public void actionPerformed(ActionEvent e) {

      if (state == PLAYING) {
        RTSPSeqNb++;
        send_RTSP_request("PAUSE");
        if (parse_server_response() != 200)
          System.out.println("Invalid Server Response");
        else {
          state = READY;
          System.out.println("New RTSP state: READY");
          timer.stop();
        }
      }
    }
  }

  // Handler for Teardown button
  class tearButtonListener implements ActionListener {
    public void actionPerformed(ActionEvent e) {

      if (state == INIT) {
        return;
      }

      // increase RTSP sequence number
      RTSPSeqNb++;

      // Send TEARDOWN message to the server
      send_RTSP_request("TEARDOWN");

      // Wait for the response
      if (parse_server_response() != 200)
        System.out.println("Invalid Server Response");
      else {
        closeCurrentSession();
        System.out.println("Sessao encerrada.");
        System.exit(0);
      }
    }
  }

  private void closeCurrentSession() {
    timer.stop();
    state = INIT;
    System.out.println("New RTSP state: INIT");

    try {
      if (RTPsocket != null && !RTPsocket.isClosed()) {
        RTPsocket.close();
      }
      if (RTSPsocket != null && !RTSPsocket.isClosed()) {
        RTSPsocket.close();
      }
    } catch (IOException ignored) {
    }

    RTSPBufferedReader = null;
    RTSPBufferedWriter = null;
    RTSPSeqNb = 0;
    RTSPid = 0;
    iconLabel.setIcon(null);
  }

  class timerListener implements ActionListener {
    public void actionPerformed(ActionEvent e) {
      rcvdp = new DatagramPacket(buf, buf.length);
      try {
        RTPsocket.receive(rcvdp);
        RTPpacket rtp_packet = new RTPpacket(rcvdp.getData(), rcvdp.getLength());
        System.out.println("Got RTP packet with SeqNum # " + rtp_packet.getsequencenumber() + " TimeStamp "
            + rtp_packet.gettimestamp() + " ms, of type " + rtp_packet.getpayloadtype());
        rtp_packet.printheader();
        int payload_length = rtp_packet.getpayload_length();
        byte[] payload = new byte[payload_length];
        rtp_packet.getpayload(payload);
        Toolkit toolkit = Toolkit.getDefaultToolkit();
        Image image = toolkit.createImage(payload, 0, payload_length);
        icon = new ImageIcon(image);
        iconLabel.setIcon(icon);
      } catch (InterruptedIOException iioe) {
      } catch (IOException ioe) {
        System.out.println("Exception caught: " + ioe);
      }
    }
  }

  private int parse_server_response() {
    int reply_code = 0;
    if (RTSPBufferedReader == null) {
      System.out.println("Cliente nao conectado ao servidor RTSP.");
      return 0;
    }
    try {
      String StatusLine = RTSPBufferedReader.readLine();
      if (StatusLine == null) {
        System.out.println("Conexao RTSP encerrada pelo servidor.");
        return 0;
      }
      System.out.println(StatusLine);
      StringTokenizer tokens = new StringTokenizer(StatusLine);
      tokens.nextToken();
      reply_code = Integer.parseInt(tokens.nextToken());
      if (reply_code == 200) {
        String SeqNumLine = RTSPBufferedReader.readLine();
        System.out.println(SeqNumLine);
        String SessionLine = RTSPBufferedReader.readLine();
        System.out.println(SessionLine);
        tokens = new StringTokenizer(SessionLine);
        tokens.nextToken();
        RTSPid = Integer.parseInt(tokens.nextToken());
      }
    } catch (Exception ex) {
      System.out.println("Exception caught: " + ex);
      System.exit(0);
    }

    return (reply_code);
  }

  private void send_RTSP_request(String request_type) {
    if (RTSPBufferedWriter == null) {
      System.out.println("Cliente nao conectado ao servidor RTSP.");
      return;
    }
    try {
      RTSPBufferedWriter.write(request_type + " " + VideoFileName + " RTSP/1.0" + CRLF);
      RTSPBufferedWriter.write("CSeq: " + RTSPSeqNb + CRLF);
      if (request_type.equals("SETUP"))
        RTSPBufferedWriter.write("Transport: RTP/UDP; client_port= " + RTP_RCV_PORT + CRLF);
      else
        RTSPBufferedWriter.write("Session: " + RTSPid + CRLF);

      RTSPBufferedWriter.flush();
    } catch (Exception ex) {
      System.out.println("Exception caught: " + ex);
      System.exit(0);
    }
  }

}
