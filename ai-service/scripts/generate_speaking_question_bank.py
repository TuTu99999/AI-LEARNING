#!/usr/bin/env python3
"""Generate the project-authored IELTS-style Speaking question bank.

The prompts are original practice material, not recalled or copied live IELTS
questions.  Keeping the source data in Python makes the generated JSON
deterministic and easy to validate during CI or local data refreshes.
"""

from __future__ import annotations

import argparse
import json
from pathlib import Path


TOPICS = [
    {
        "id": "home_accommodation",
        "title": "Home and accommodation",
        "aliases": ["home", "housing", "neighbourhood", "accommodation"],
        "part1": [
            "What kind of home do you live in?",
            "Which room in your home do you use most often?",
            "What do you like most about the area where you live?",
            "Is there anything you would like to change about your home?",
            "How long have you lived in your current accommodation?",
            "Would you prefer to live in a house or an apartment in the future?",
            "Do you know many of your neighbours?",
            "What makes a home feel comfortable to you?",
        ],
        "part2": [
            "Describe a home you enjoyed visiting. You should say where it was, who lived there, what it looked like, and explain why you enjoyed visiting it.",
            "Describe a room you would like to improve. You should say which room it is, what it is like now, what changes you would make, and explain why those changes would help.",
            "Describe an area where you would like to live. You should say where it is, what homes are available there, what facilities it has, and explain why it appeals to you.",
            "Describe something useful in your home. You should say what it is, where it is kept, how often you use it, and explain why it is useful.",
        ],
        "part3": [
            "Why do housing preferences change as people get older?",
            "What are the main advantages and disadvantages of living in a large city?",
            "How can governments make housing more affordable?",
            "Why are some neighbourhoods more closely connected than others?",
            "Should new homes be required to meet environmental standards?",
            "How has remote work affected what people want from their homes?",
            "Is preserving old residential buildings more important than building new ones?",
            "What services are essential for a good residential area?",
        ],
    },
    {
        "id": "family_friends",
        "title": "Family and friends",
        "aliases": ["family", "friends", "friendship", "relatives"],
        "part1": [
            "How often do you spend time with your family?",
            "What activities do you usually do with your friends?",
            "Who are you most similar to in your family?",
            "Do you prefer having a few close friends or many acquaintances?",
            "How do you usually keep in touch with relatives who live far away?",
            "What qualities do you value in a friend?",
            "Did you spend more time with friends when you were younger?",
            "Is it easy for you to make new friends?",
        ],
        "part2": [
            "Describe a friend who has helped you. You should say who the person is, how you met, what help they gave you, and explain how you felt about it.",
            "Describe a family celebration you remember well. You should say what was celebrated, where it happened, who attended, and explain why it was memorable.",
            "Describe a person in your family you admire. You should say who the person is, what they are like, what they have achieved, and explain why you admire them.",
            "Describe an enjoyable day you spent with friends. You should say when it was, where you went, what you did, and explain why you enjoyed it.",
        ],
        "part3": [
            "How have family relationships changed in recent generations?",
            "Why do some friendships last longer than others?",
            "Does social media strengthen or weaken close relationships?",
            "What responsibilities should adult children have toward their parents?",
            "How can moving to another country affect family relationships?",
            "Are friendships at work different from friendships outside work?",
            "Why might people find it harder to make friends as adults?",
            "Should schools teach children how to resolve conflicts with others?",
        ],
    },
    {
        "id": "work",
        "title": "Work",
        "aliases": ["work", "jobs", "career", "employment"],
        "part1": [
            "Do you work or are you a student?",
            "What part of your work or studies do you enjoy most?",
            "What is the busiest time of your working or study day?",
            "Would you like to change your job or field of study in the future?",
            "Do you prefer working alone or with other people?",
            "What skill is most useful in your work or studies?",
            "How do you organise your daily tasks?",
            "What kind of job would you never want to do?",
        ],
        "part2": [
            "Describe a job you would like to try. You should say what the job is, what skills it requires, where you could do it, and explain why it interests you.",
            "Describe a person who is good at their job. You should say who the person is, what work they do, how you know them, and explain why they are good at it.",
            "Describe a difficult task you completed at work or school. You should say what it was, why it was difficult, how you completed it, and explain what you learned.",
            "Describe a workplace you have visited. You should say where it was, why you went there, what you noticed, and explain what impression it made on you.",
        ],
        "part3": [
            "What factors make a job satisfying?",
            "How is technology changing the skills employees need?",
            "Should employers allow staff to work from home whenever possible?",
            "Why do some people change careers several times?",
            "Is a high salary more important than meaningful work?",
            "What can governments do to reduce unemployment among young people?",
            "How should companies support employees' mental health?",
            "Will shorter working weeks become common in the future?",
        ],
    },
    {
        "id": "education",
        "title": "Education",
        "aliases": ["education", "school", "university", "learning"],
        "part1": [
            "What subject are you studying, or what did you study?",
            "Which school subject did you enjoy most?",
            "Do you prefer studying in the morning or in the evening?",
            "What makes a lesson interesting for you?",
            "Do you often study with other people?",
            "How do you use technology when you study?",
            "Is there a skill you would like to learn soon?",
            "Who was your favourite teacher?",
        ],
        "part2": [
            "Describe a teacher who influenced you. You should say who the teacher was, what they taught, how they taught you, and explain why they influenced you.",
            "Describe something useful you learned outside school. You should say what it was, where you learned it, how you use it, and explain why it is useful.",
            "Describe a course you would like to take. You should say what the course is, where you could take it, what you would learn, and explain why you want to take it.",
            "Describe a school or university event you enjoyed. You should say what it was, when it happened, who took part, and explain why you enjoyed it.",
        ],
        "part3": [
            "What qualities make someone an effective teacher?",
            "Should schools give more attention to practical skills?",
            "How has online learning changed access to education?",
            "Are examinations the best way to measure student ability?",
            "What should universities do to prepare students for employment?",
            "Why do educational opportunities differ between regions?",
            "Should adults continue formal learning throughout their careers?",
            "How might artificial intelligence change classroom teaching?",
        ],
    },
    {
        "id": "hobbies_free_time",
        "title": "Hobbies and free time",
        "aliases": ["hobbies", "free time", "leisure", "relaxation"],
        "part1": [
            "What do you usually do in your free time?",
            "Do you have a hobby that you have enjoyed for a long time?",
            "Would you like to spend more time on your hobbies?",
            "Did you have different hobbies as a child?",
            "Do you prefer indoor or outdoor leisure activities?",
            "Is there a new hobby you would like to try?",
            "Do you usually relax alone or with other people?",
            "How important is free time in your daily life?",
        ],
        "part2": [
            "Describe a hobby you enjoy. You should say what it is, when you started it, how often you do it, and explain why you enjoy it.",
            "Describe a leisure activity you tried for the first time. You should say what it was, where you tried it, who was with you, and explain how you felt.",
            "Describe a place where you like to relax. You should say where it is, when you go there, what you do there, and explain why it helps you relax.",
            "Describe something creative you have made. You should say what you made, what materials you used, how long it took, and explain how you felt about it.",
        ],
        "part3": [
            "Why do people need hobbies?",
            "How has technology changed the way people spend their leisure time?",
            "Do people today have enough free time?",
            "Why are some hobbies more popular with particular age groups?",
            "Should employers encourage workers to have interests outside work?",
            "Can a hobby become less enjoyable when it becomes a profession?",
            "What leisure facilities should local governments provide?",
            "Are expensive hobbies more rewarding than inexpensive ones?",
        ],
    },
    {
        "id": "travel",
        "title": "Travel",
        "aliases": ["travel", "holidays", "tourism", "journeys"],
        "part1": [
            "Do you enjoy travelling?",
            "What kind of places do you like to visit?",
            "How do you usually plan a trip?",
            "Do you prefer travelling alone or with other people?",
            "What was the last place you visited?",
            "Is there a country you would particularly like to visit?",
            "Do you take many photographs when you travel?",
            "What is the most difficult part of travelling for you?",
        ],
        "part2": [
            "Describe a memorable journey. You should say where you went, how you travelled, who went with you, and explain why the journey was memorable.",
            "Describe a place you would like to visit for a holiday. You should say where it is, what you know about it, what you would do there, and explain why you want to visit.",
            "Describe a trip that did not go as planned. You should say where you were going, what went wrong, what you did, and explain how you felt.",
            "Describe a tourist attraction in your country. You should say where it is, what visitors can see there, when it is best to visit, and explain why it is popular.",
        ],
        "part3": [
            "How does tourism affect local communities?",
            "Why do some people prefer international travel to domestic travel?",
            "Should popular tourist destinations limit visitor numbers?",
            "How might climate concerns change tourism in the future?",
            "What can travellers learn from visiting other cultures?",
            "Does social media influence where people choose to travel?",
            "Who should pay for damage caused by mass tourism?",
            "Will virtual experiences ever replace physical travel?",
        ],
    },
    {
        "id": "technology",
        "title": "Technology",
        "aliases": ["technology", "internet", "devices", "digital life"],
        "part1": [
            "What piece of technology do you use most often?",
            "How much time do you spend online each day?",
            "Do you find it easy to learn how to use new devices?",
            "What was the first electronic device you owned?",
            "Do you prefer communicating by phone call or by message?",
            "Is there any technology you try not to use?",
            "How does technology help you study or work?",
            "Would you like to buy a new device soon?",
        ],
        "part2": [
            "Describe a piece of technology you find useful. You should say what it is, when you started using it, what you use it for, and explain why it is useful.",
            "Describe a time when technology caused you a problem. You should say what happened, what device or service was involved, how you solved it, and explain how you felt.",
            "Describe an app or website you often use. You should say what it is, how you discovered it, what you do with it, and explain why you use it often.",
            "Describe a technological invention you would like to understand better. You should say what it is, where you heard about it, what it can do, and explain why it interests you.",
        ],
        "part3": [
            "How has technology changed the way people communicate?",
            "What problems can result from excessive use of digital devices?",
            "Should children have limits on their screen time?",
            "How can governments reduce the digital divide?",
            "Will artificial intelligence create more jobs than it replaces?",
            "How should personal data be protected online?",
            "Why do some older people find new technology difficult to use?",
            "Should important public services always offer a non-digital option?",
        ],
    },
    {
        "id": "environment",
        "title": "Environment",
        "aliases": ["environment", "nature", "climate", "sustainability"],
        "part1": [
            "Do you often spend time in natural places?",
            "What environmental problem is noticeable where you live?",
            "Do you try to reduce the amount of waste you produce?",
            "How often do you use reusable bags or bottles?",
            "Did you learn about the environment at school?",
            "Would you like to live closer to nature?",
            "What kind of weather do you enjoy most?",
            "Is recycling convenient in your area?",
        ],
        "part2": [
            "Describe a natural place you would like to protect. You should say where it is, what it looks like, why it is important, and explain how it could be protected.",
            "Describe an environmentally friendly action you take. You should say what it is, when you started doing it, how often you do it, and explain why it matters to you.",
            "Describe a time when you noticed pollution. You should say where you were, what type of pollution you saw, how people reacted, and explain how it affected you.",
            "Describe an animal or plant that interests you. You should say what it is, where it lives, what you know about it, and explain why it interests you.",
        ],
        "part3": [
            "Should individuals or governments bear more responsibility for environmental protection?",
            "Why is it difficult to persuade people to change environmentally harmful habits?",
            "How can cities reduce air pollution?",
            "Should companies pay more for the waste they produce?",
            "What are the benefits of teaching environmental issues at school?",
            "Can economic growth continue without damaging the environment?",
            "How might climate change influence where people live?",
            "Are international agreements effective in solving environmental problems?",
        ],
    },
    {
        "id": "health_fitness",
        "title": "Health and fitness",
        "aliases": ["health", "fitness", "exercise", "well-being"],
        "part1": [
            "What do you do to stay healthy?",
            "How often do you exercise?",
            "Do you prefer exercising indoors or outdoors?",
            "Did you play much sport as a child?",
            "What helps you relax after a busy day?",
            "Do you think you get enough sleep?",
            "Is healthy food easy to find where you live?",
            "Would you like to improve any of your health habits?",
        ],
        "part2": [
            "Describe a healthy habit you developed. You should say what the habit is, when you started it, what helped you continue, and explain how it benefits you.",
            "Describe a physical activity you enjoy. You should say what it is, where you do it, who you do it with, and explain why you enjoy it.",
            "Describe a time when you felt very energetic. You should say when it was, what you were doing, why you had energy, and explain how you felt.",
            "Describe some health advice you found useful. You should say what the advice was, who gave it to you, whether you followed it, and explain why it was useful.",
        ],
        "part3": [
            "Why are lifestyle-related illnesses becoming more common?",
            "Should governments regulate food that contains large amounts of sugar?",
            "How can employers encourage healthier workplaces?",
            "Why do some people struggle to exercise regularly?",
            "Should public healthcare focus more on prevention than treatment?",
            "How has social media affected people's attitudes toward their bodies?",
            "What health challenges are associated with an ageing population?",
            "Should schools provide more education about mental health?",
        ],
    },
    {
        "id": "food",
        "title": "Food",
        "aliases": ["food", "cooking", "meals", "diet"],
        "part1": [
            "What kind of food do you enjoy eating?",
            "How often do you cook for yourself?",
            "What meal is popular in your hometown?",
            "Do you prefer eating at home or in restaurants?",
            "Have your eating habits changed in recent years?",
            "Is there any food you disliked as a child?",
            "Do you enjoy trying food from other countries?",
            "What is your most important meal of the day?",
        ],
        "part2": [
            "Describe a meal you enjoyed with other people. You should say where it took place, who was there, what you ate, and explain why you enjoyed it.",
            "Describe a dish you know how to prepare. You should say what it is, what ingredients are needed, how it is made, and explain when you usually prepare it.",
            "Describe a food you tried for the first time. You should say what it was, where you tried it, what it tasted like, and explain whether you would eat it again.",
            "Describe a restaurant or cafe you like. You should say where it is, what it serves, how often you go there, and explain why you like it.",
        ],
        "part3": [
            "Why are traditional diets changing in many countries?",
            "Should governments do more to make healthy food affordable?",
            "How does advertising influence children's food choices?",
            "What are the advantages and disadvantages of imported food?",
            "Why has food delivery become so popular?",
            "Should schools teach all students how to cook?",
            "How can food waste be reduced?",
            "Will laboratory-grown food become widely accepted?",
        ],
    },
    {
        "id": "transport",
        "title": "Transport",
        "aliases": ["transport", "traffic", "commuting", "vehicles"],
        "part1": [
            "How do you usually travel around your town or city?",
            "How long does your daily journey to work or school take?",
            "Do you often use public transport?",
            "What do you usually do while travelling?",
            "Is traffic a problem where you live?",
            "Can you ride a bicycle?",
            "What form of transport did you use most as a child?",
            "Would you like to own an electric vehicle?",
        ],
        "part2": [
            "Describe a journey you make regularly. You should say where you go, how you travel, how long it takes, and explain how you feel about the journey.",
            "Describe a time when public transport was delayed. You should say where you were going, what caused the delay, what you did, and explain how it affected you.",
            "Describe a vehicle you would like to own or use. You should say what it is, what it looks like, how you would use it, and explain why you want it.",
            "Describe a pleasant journey by public transport. You should say where you travelled, which transport you used, who was with you, and explain why it was pleasant.",
        ],
        "part3": [
            "What makes public transport attractive to commuters?",
            "Should city centres restrict private cars?",
            "How can transport systems become more accessible to older people?",
            "Will autonomous vehicles make roads safer?",
            "Why do some people continue driving despite severe traffic congestion?",
            "Who should pay for improvements to public transport?",
            "How does transport infrastructure affect economic development?",
            "What changes in transport are likely over the next twenty years?",
        ],
    },
    {
        "id": "media_advertising",
        "title": "Media and advertising",
        "aliases": ["media", "advertising", "news", "social media"],
        "part1": [
            "How do you usually get the news?",
            "Do you watch advertisements on television or online?",
            "What type of media do you use most often?",
            "Have your news habits changed in recent years?",
            "Do advertisements ever influence what you buy?",
            "Do you prefer reading news or watching it?",
            "Is there a social media platform you avoid?",
            "How often do you share news with other people?",
        ],
        "part2": [
            "Describe an advertisement you remember. You should say where you saw it, what it advertised, what happened in it, and explain why you remember it.",
            "Describe a news story that interested you. You should say what it was about, where you heard or read it, why you followed it, and explain what you learned.",
            "Describe a useful piece of information you found online. You should say what it was, where you found it, how you used it, and explain why it was useful.",
            "Describe a television or online programme you enjoy. You should say what it is, when you watch it, what it is about, and explain why you enjoy it.",
        ],
        "part3": [
            "How can people tell whether online news is reliable?",
            "Should advertising aimed at children be restricted?",
            "Why do negative news stories often receive more attention?",
            "How has social media changed political communication?",
            "Should online platforms be responsible for false information posted by users?",
            "What effect does personalised advertising have on consumers?",
            "Will traditional newspapers disappear completely?",
            "How important is independent journalism to society?",
        ],
    },
    {
        "id": "culture_traditions",
        "title": "Culture and traditions",
        "aliases": ["culture", "traditions", "customs", "heritage"],
        "part1": [
            "Is there a tradition your family follows?",
            "What festival is important in your country?",
            "Do you enjoy learning about other cultures?",
            "Do young people in your area wear traditional clothes?",
            "What traditional food is popular where you live?",
            "Have any local customs changed during your lifetime?",
            "Do you visit museums or cultural sites?",
            "Would you like to learn a traditional skill?",
        ],
        "part2": [
            "Describe a cultural celebration you attended. You should say what it was, where and when it happened, what people did, and explain how you felt about it.",
            "Describe a tradition that is important to your family. You should say what it is, when it happens, who takes part, and explain why it is important.",
            "Describe a historic place you have visited. You should say where it is, what you saw there, what you learned, and explain why the visit was interesting.",
            "Describe a traditional object or piece of clothing. You should say what it is, what it looks like, when it is used, and explain what it represents.",
        ],
        "part3": [
            "Why do some traditions survive while others disappear?",
            "Can tourism help preserve culture without changing it?",
            "Should governments spend public money protecting historic buildings?",
            "How does migration influence national culture?",
            "Is cultural identity becoming weaker because of globalisation?",
            "What role should schools play in teaching local traditions?",
            "Can traditions sometimes prevent positive social change?",
            "How can museums attract younger visitors?",
        ],
    },
    {
        "id": "books_reading",
        "title": "Books and reading",
        "aliases": ["books", "reading", "literature", "libraries"],
        "part1": [
            "How often do you read for pleasure?",
            "What kind of books or articles do you prefer?",
            "Do you prefer printed books or electronic books?",
            "Did anyone read stories to you when you were a child?",
            "Where do you usually read?",
            "Have you ever stopped reading a book before finishing it?",
            "Do you often recommend books to other people?",
            "Would you like to read more in the future?",
        ],
        "part2": [
            "Describe a book you enjoyed reading. You should say what it was, when you read it, what it was about, and explain why you enjoyed it.",
            "Describe a story you remember from childhood. You should say what happened in it, who told or gave it to you, what you liked about it, and explain why you remember it.",
            "Describe something interesting you read online. You should say where you found it, what it was about, what you learned, and explain why it interested you.",
            "Describe a person who encouraged you to read. You should say who the person was, what they recommended, when this happened, and explain how they influenced you.",
        ],
        "part3": [
            "Why do some people lose interest in reading as they get older?",
            "Should public libraries offer more than books?",
            "How does reading fiction benefit people?",
            "Will electronic books eventually replace printed books?",
            "What can schools do to encourage children to read?",
            "Why are certain books popular across different cultures?",
            "Is listening to an audiobook equivalent to reading a book?",
            "How has short-form online content affected people's concentration?",
        ],
    },
    {
        "id": "music_films",
        "title": "Music and films",
        "aliases": ["music", "films", "cinema", "entertainment"],
        "part1": [
            "What kind of music do you listen to?",
            "How often do you watch films?",
            "Do you prefer watching films at home or at the cinema?",
            "Did you learn to play a musical instrument?",
            "When do you usually listen to music?",
            "Have your tastes in films changed over time?",
            "Do you enjoy live music performances?",
            "Is there a film you would like to watch again?",
        ],
        "part2": [
            "Describe a film that made a strong impression on you. You should say what it was, when you watched it, what happened in it, and explain why it affected you.",
            "Describe a song or piece of music you enjoy. You should say what it is, when you first heard it, when you listen to it, and explain why you like it.",
            "Describe a live performance you attended or would like to attend. You should say what kind of performance it is, where it takes place, who performs, and explain why it interests you.",
            "Describe an actor, musician, or filmmaker you admire. You should say who the person is, what work they are known for, how you discovered them, and explain why you admire them.",
        ],
        "part3": [
            "Why do music and films have such a strong emotional effect?",
            "How have streaming services changed the entertainment industry?",
            "Should governments provide financial support for local films and music?",
            "Why does entertainment from some countries become popular worldwide?",
            "Do celebrities have too much influence on young people?",
            "Will cinemas remain important in the future?",
            "How can music help people from different cultures communicate?",
            "Should violent content in films be more strictly controlled?",
        ],
    },
    {
        "id": "sports",
        "title": "Sports",
        "aliases": ["sports", "games", "athletes", "competition"],
        "part1": [
            "Do you play any sports?",
            "What sport is popular in your country?",
            "Do you prefer team sports or individual sports?",
            "Did you enjoy physical education at school?",
            "How often do you watch sporting events?",
            "Is there a sport you would like to learn?",
            "Who do you usually exercise or play sport with?",
            "Have your sporting interests changed over time?",
        ],
        "part2": [
            "Describe a sport you enjoy watching or playing. You should say what it is, how you became interested in it, how often you follow it, and explain why you enjoy it.",
            "Describe a sporting event you remember. You should say what the event was, where you watched it, who took part, and explain why it was memorable.",
            "Describe an athlete you admire. You should say who the athlete is, what sport they do, what they have achieved, and explain why you admire them.",
            "Describe a new sport you would like to try. You should say what it is, where you could try it, what equipment is needed, and explain why you want to try it.",
        ],
        "part3": [
            "Why are some sports much more popular than others?",
            "Should professional athletes earn very high salaries?",
            "What are the benefits of competitive sport for children?",
            "How can cities encourage residents to be more physically active?",
            "Why do countries invest heavily in international sporting events?",
            "Should dangerous sports be more strictly regulated?",
            "How has technology changed professional sport?",
            "Is winning too important in modern sport?",
        ],
    },
    {
        "id": "shopping_consumerism",
        "title": "Shopping and consumerism",
        "aliases": ["shopping", "consumerism", "products", "money"],
        "part1": [
            "Do you enjoy shopping?",
            "What do you usually buy online?",
            "Do you compare prices before buying something?",
            "Is there a shop you visit regularly?",
            "Do advertisements affect your shopping choices?",
            "Have you ever bought something and regretted it?",
            "Do you prefer paying with cash or electronically?",
            "What was the last useful thing you bought?",
        ],
        "part2": [
            "Describe something useful you bought. You should say what it was, where you bought it, why you bought it, and explain how it has been useful.",
            "Describe a shopping experience you remember. You should say where it happened, what you wanted to buy, what happened, and explain why you remember it.",
            "Describe an expensive item you would like to own. You should say what it is, how much it might cost, how you would use it, and explain why you want it.",
            "Describe a gift you chose for someone. You should say who it was for, what you chose, where you found it, and explain why you selected it.",
        ],
        "part3": [
            "Why do people sometimes buy things they do not need?",
            "How has online shopping affected traditional shops?",
            "Should consumers consider environmental impact when choosing products?",
            "Why are luxury brands attractive to some people?",
            "How can governments protect consumers from dishonest businesses?",
            "Is repairing old products better than replacing them?",
            "How does easy access to credit affect spending habits?",
            "Will physical shops still be necessary in the future?",
        ],
    },
    {
        "id": "cities_countryside",
        "title": "Cities and countryside",
        "aliases": ["cities", "countryside", "urban", "rural"],
        "part1": [
            "Do you live in a city or in the countryside?",
            "What do you like most about the place where you live?",
            "Is your area usually quiet or busy?",
            "Are there enough green spaces near your home?",
            "Would you like to move somewhere different?",
            "What changes have happened in your area recently?",
            "Do you often visit the countryside?",
            "What is the best way to travel around your area?",
        ],
        "part2": [
            "Describe a city you enjoyed visiting. You should say where it is, when you visited, what you did there, and explain why you enjoyed it.",
            "Describe a place in the countryside you know. You should say where it is, what it looks like, what people do there, and explain how you feel about it.",
            "Describe a change that improved your local area. You should say what changed, when it happened, who benefited, and explain why it was an improvement.",
            "Describe a public place in your town or city. You should say where it is, what it is used for, who goes there, and explain why it is important.",
        ],
        "part3": [
            "Why do large cities continue to attract new residents?",
            "What problems are caused by rapid urban growth?",
            "How can rural communities retain young people?",
            "Should governments move public institutions away from capital cities?",
            "What makes a city a good place for families?",
            "How can urban planners create stronger communities?",
            "Will remote work reduce migration to large cities?",
            "How should development be balanced with protection of rural land?",
        ],
    },
    {
        "id": "people_relationships",
        "title": "People and relationships",
        "aliases": ["people", "relationships", "communication", "personality"],
        "part1": [
            "Do you enjoy meeting new people?",
            "What kind of people do you find easy to talk to?",
            "Are you good at remembering people's names?",
            "Do you prefer face-to-face conversations or online conversations?",
            "Who do you speak to when you need advice?",
            "Have you met anyone interesting recently?",
            "Do you think you are a patient person?",
            "What makes communication difficult between people?",
        ],
        "part2": [
            "Describe someone you enjoy talking to. You should say who the person is, how you know them, what you talk about, and explain why you enjoy the conversations.",
            "Describe a person you met only once but remember well. You should say who the person was, where you met, what you discussed, and explain why you remember them.",
            "Describe a time when you helped another person. You should say who you helped, what problem they had, what you did, and explain how you felt afterward.",
            "Describe a disagreement you resolved. You should say who was involved, what the disagreement was about, how it was resolved, and explain what you learned.",
        ],
        "part3": [
            "Why are communication skills important in professional life?",
            "How do cultural differences affect communication?",
            "Are people becoming less patient with one another?",
            "What causes misunderstandings between generations?",
            "Should public figures be expected to behave as role models?",
            "How can communities reduce loneliness?",
            "Why do first impressions sometimes prove inaccurate?",
            "Has online communication made relationships less personal?",
        ],
    },
    {
        "id": "society_public_services",
        "title": "Society and public services",
        "aliases": ["society", "public services", "community", "government"],
        "part1": [
            "What public service do you use most often?",
            "Is your local library or community centre popular?",
            "Do you feel safe walking in your area?",
            "Have public facilities near you improved recently?",
            "Do you ever take part in community activities?",
            "Is it easy to get medical help where you live?",
            "What service would you most like to improve locally?",
            "How do people receive information from local authorities?",
        ],
        "part2": [
            "Describe a public service that is important in your area. You should say what it is, who uses it, how well it works, and explain why it is important.",
            "Describe a community activity you joined or observed. You should say what it was, where it happened, who participated, and explain what value it had.",
            "Describe a public building you have visited. You should say where it is, what it is used for, what it looks like, and explain what you thought of it.",
            "Describe a change you would make to improve your community. You should say what you would change, who would benefit, how it could be done, and explain why it is needed.",
        ],
        "part3": [
            "Which public services should always be provided free of charge?",
            "How can governments decide which services deserve the most funding?",
            "Why do some people avoid participating in community life?",
            "Should private companies be allowed to operate essential public services?",
            "How can public services better support people with disabilities?",
            "What responsibilities do citizens have toward their communities?",
            "How might an ageing population affect public spending?",
            "Can technology make government services more accessible to everyone?",
        ],
    },
]


EXPECTED_TOPIC_COUNT = 20
EXPECTED_PER_TOPIC = {"part1": 8, "part2": 4, "part3": 8}


def validate(topics: list[dict]) -> None:
    if len(topics) != EXPECTED_TOPIC_COUNT:
        raise ValueError(f"Expected {EXPECTED_TOPIC_COUNT} topics, got {len(topics)}")

    topic_ids: set[str] = set()
    questions: set[str] = set()
    for topic in topics:
        topic_id = topic["id"]
        if topic_id in topic_ids:
            raise ValueError(f"Duplicate topic id: {topic_id}")
        topic_ids.add(topic_id)

        for part, expected_count in EXPECTED_PER_TOPIC.items():
            items = topic.get(part, [])
            if len(items) != expected_count:
                raise ValueError(
                    f"{topic_id}.{part}: expected {expected_count}, got {len(items)}"
                )
            for question in items:
                normalized = " ".join(question.lower().split())
                if normalized in questions:
                    raise ValueError(f"Duplicate question: {question}")
                questions.add(normalized)


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument(
        "--output",
        type=Path,
        default=Path(__file__).resolve().parents[1] / "speaking_question_bank.json",
    )
    args = parser.parse_args()

    validate(TOPICS)
    payload = {
        "version": "1.0.0",
        "scope": "IELTS-style Speaking MVP practice bank",
        "source": "Project-authored original practice material",
        "official_ielts_material": False,
        "status": "approved_for_development",
        "topic_count": len(TOPICS),
        "question_count": sum(
            len(topic[part])
            for topic in TOPICS
            for part in EXPECTED_PER_TOPIC
        ),
        "topics": TOPICS,
    }
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(
        json.dumps(payload, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )
    print(
        f"Generated {payload['topic_count']} topics and "
        f"{payload['question_count']} prompts at {args.output}"
    )


if __name__ == "__main__":
    main()
