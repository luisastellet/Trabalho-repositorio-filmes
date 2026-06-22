/* ------------------
   Server
   usage: java Server [RTSP listening port]
   ---------------------- */

import java.io.*;
import java.net.*;
import java.awt.*;
import java.util.*;
import java.awt.event.*;
import javax.swing.*;
import javax.swing.Timer;

public class Server extends JFrame implements ActionListener {

  DatagramSocket RTPsocket;
  DatagramPacket senddp;

  InetAddress ClientIPAddr;
  int RTP_dest_port = 0;

  JLabel label;

  int imagenb = 0;
  VideoStream video;
  static int MJPEG_TYPE = 26;
  static int FRAME_PERIOD = 100;
  static int VIDEO_LENGTH = 500;

  Timer timer;
  byte[] buf;

  final static int INIT = 0;
  final static int READY = 1;
  final static int PLAYING = 2;
  final static int SETUP = 3;
  final static int PLAY = 4;
  final static int PAUSE = 5;
  final static int TEARDOWN = 6;

  static int state;
  Socket RTSPsocket;
  static BufferedReader RTSPBufferedReader;
  static BufferedWriter RTSPBufferedWriter;
  static String VideoFileName;
  static int RTSP_ID = 123456;
  int RTSPSeqNb = 0;

  final static String CRLF = "\r\n";

  public Server() {
    super("Server");
    timer = new Timer(FRAME_PERIOD, this);
    timer.setInitialDelay(0);
    timer.setCoalesce(true);
    buf = new byte[15000];
    addWindowListener(new WindowAdapter() {
      public void windowClosing(WindowEvent e) {
        timer.stop();
        System.exit(0);
      }
    });
    label = new JLabel("Send frame #        ", JLabel.CENTER);
    getContentPane().add(label, BorderLayout.CENTER);
  }

  public static void main(String argv[]) throws Exception {
    Server theServer = new Server();
    theServer.pack();
    theServer.setVisible(true);
    int RTSPport = Integer.parseInt(argv[0]);
    ServerSocket listenSocket = new ServerSocket(RTSPport);
    boolean serverActive = true;
    while (serverActive) {
      // wait for a client connection
      theServer.RTSPsocket = listenSocket.accept();
      theServer.ClientIPAddr = theServer.RTSPsocket.getInetAddress();

      // init per-session state
      state = INIT;
      theServer.imagenb = 0;
      theServer.RTSPSeqNb = 0;

      RTSPBufferedReader = new BufferedReader(new InputStreamReader(theServer.RTSPsocket.getInputStream()));
      RTSPBufferedWriter = new BufferedWriter(new OutputStreamWriter(theServer.RTSPsocket.getOutputStream()));

      int request_type;
      boolean sessionActive = true;

      while (sessionActive) {
        request_type = theServer.parse_RTSP_request();
        if (request_type == -1) {
          sessionActive = false;
          serverActive = false;
        } else if ((request_type == SETUP) && (state == INIT)) {
          state = READY;
          System.out.println("New RTSP state: READY");

          theServer.send_RTSP_response();

          theServer.video = new VideoStream(VideoFileName);
          theServer.imagenb = 0;

          if (theServer.RTPsocket != null && !theServer.RTPsocket.isClosed()) {
            theServer.RTPsocket.close();
          }
          theServer.RTPsocket = new DatagramSocket();
        } else if ((request_type == PLAY) && (state == READY)) {
          theServer.send_RTSP_response();
          theServer.timer.start();
          state = PLAYING;
          System.out.println("New RTSP state: PLAYING");
        } else if ((request_type == PAUSE) && (state == PLAYING)) {
          theServer.send_RTSP_response();
          theServer.timer.stop();
          state = READY;
          System.out.println("New RTSP state: READY");
        } else if (request_type == TEARDOWN) {
          theServer.send_RTSP_response();
          theServer.timer.stop();
          state = INIT;
          sessionActive = false;
          serverActive = false;
        }
      }

      theServer.timer.stop();
      if (theServer.RTPsocket != null && !theServer.RTPsocket.isClosed()) {
        theServer.RTPsocket.close();
      }
      if (theServer.RTSPsocket != null && !theServer.RTSPsocket.isClosed()) {
        theServer.RTSPsocket.close();
      }
    }
    listenSocket.close();
    theServer.timer.stop();
    theServer.dispose();
    System.exit(0);
  }

  public void actionPerformed(ActionEvent e) {
    if (imagenb < VIDEO_LENGTH) {
      imagenb++;
      try {
        int image_length = video.getnextframe(buf);
        RTPpacket rtp_packet = new RTPpacket(MJPEG_TYPE, imagenb, imagenb * FRAME_PERIOD, buf, image_length);

        // get to total length of the full rtp packet to send
        int packet_length = rtp_packet.getlength();

        // retrieve the packet bitstream and store it in an array of bytes
        byte[] packet_bits = new byte[packet_length];
        rtp_packet.getpacket(packet_bits);

        // send the packet as a DatagramPacket over the UDP socket
        senddp = new DatagramPacket(packet_bits, packet_length, ClientIPAddr, RTP_dest_port);
        RTPsocket.send(senddp);

        // System.out.println("Send frame #"+imagenb);
        // print the header bitstream
        rtp_packet.printheader();

        // update GUI
        label.setText("Send frame #" + imagenb);
      } catch (Exception ex) {
        System.out.println("Exception caught: " + ex);
        System.exit(0);
      }
    } else {
      // if we have reached the end of the video file, stop the timer
      timer.stop();
    }
  }

  // ------------------------------------
  // Parse RTSP Request
  // ------------------------------------
  private int parse_RTSP_request() {
    int request_type = -1;
    try {
      // parse request line and extract the request_type:
      String RequestLine = RTSPBufferedReader.readLine();
      if (RequestLine == null) {
        return -1;
      }
      // System.out.println("RTSP Server - Received from Client:");
      System.out.println(RequestLine);

      StringTokenizer tokens = new StringTokenizer(RequestLine);
      String request_type_string = tokens.nextToken();

      // convert to request_type structure:
      if ((new String(request_type_string)).compareTo("SETUP") == 0)
        request_type = SETUP;
      else if ((new String(request_type_string)).compareTo("PLAY") == 0)
        request_type = PLAY;
      else if ((new String(request_type_string)).compareTo("PAUSE") == 0)
        request_type = PAUSE;
      else if ((new String(request_type_string)).compareTo("TEARDOWN") == 0)
        request_type = TEARDOWN;

      if (request_type == SETUP) {
        // extract VideoFileName from RequestLine
        VideoFileName = tokens.nextToken();
      }

      // parse the SeqNumLine and extract CSeq field
      String SeqNumLine = RTSPBufferedReader.readLine();
      System.out.println(SeqNumLine);
      tokens = new StringTokenizer(SeqNumLine);
      tokens.nextToken();
      RTSPSeqNb = Integer.parseInt(tokens.nextToken());

      // get LastLine
      String LastLine = RTSPBufferedReader.readLine();
      System.out.println(LastLine);

      if (request_type == SETUP) {
        // extract RTP_dest_port from LastLine
        tokens = new StringTokenizer(LastLine);
        for (int i = 0; i < 3; i++)
          tokens.nextToken(); // skip unused stuff
        RTP_dest_port = Integer.parseInt(tokens.nextToken());
      }
      // else LastLine will be the SessionId line ... do not check for now.
    } catch (Exception ex) {
      System.out.println("Exception caught: " + ex);
      return -1;
    }
    return (request_type);
  }

  // ------------------------------------
  // Send RTSP Response
  // ------------------------------------
  private void send_RTSP_response() {
    try {
      RTSPBufferedWriter.write("RTSP/1.0 200 OK" + CRLF);
      RTSPBufferedWriter.write("CSeq: " + RTSPSeqNb + CRLF);
      RTSPBufferedWriter.write("Session: " + RTSP_ID + CRLF);
      RTSPBufferedWriter.flush();
      // System.out.println("RTSP Server - Sent response to Client.");
    } catch (Exception ex) {
      System.out.println("Exception caught: " + ex);
      System.exit(0);
    }
  }
}