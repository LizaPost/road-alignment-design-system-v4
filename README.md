# Road Alignment Design System 
An application for terrain analysis and road alignment design. 
Developed as the Capstone project. 

# Project Overview 
Road Alignment Design System is a software engineering project 
focused on automating key stages of preliminary road alignment design. 
The application processes terrain survey points, 
constructs a Triangulated Irregular Network (TIN), generates contour lines, 
allows user to select start/end points and generate alignment alternatives, 
builds Longitudinal profiles for each of them, and analyzes their properties. 

# Stack 
Backend: 
- Java 
- Spring Boot 
- Maven 
- REST API 
Frontend
- HTML
- CSS
- JavaScript 
- SVG

# Architecture
Backend: handles terrain data processing, geometric calculations, validation, API endpoints. 
Frontend: terrain visualization, user interaction, profile and analysis visualization. 
Communication: API requests. 

# Getting Started 
Prerequisites: 
- JDK 26 
- Maven 
- Python 3 

Running the backend: 
Open the project in IDE and run the Spring Boot application. 
The backend starts at: http://localhost:8080 

Running the frontend: 
In the terminal, navigate to the frontend directory and start a local dev server: 
 python -m http.server 5500 

Open the application in your browser: 
http://localhost:5500